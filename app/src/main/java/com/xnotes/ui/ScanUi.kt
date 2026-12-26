package com.xnotes.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.systemBars
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.xnotes.R
import com.xnotes.ui.icons.XnotesIcons
import com.xnotes.ui.theme.LocalPalette
import com.xnotes.ui.theme.toComposeColor

/** True when the screen is roomy enough to sit preview and controls side by side. */
internal fun scanWide(maxWidth: Dp, maxHeight: Dp): Boolean {
    val w = maxWidth.value
    val h = maxHeight.value
    return (w >= 720f && h >= 320f) || (w >= 520f && w > h * 1.15f)
}

/**
 * The full-screen Sponka workspace behind the scan and trace dialogs: a sheet-coloured header and
 * footer over the desk, with the content between them. Insets and the keyboard are kept clear.
 */
@Composable
internal fun ScanWorkspace(
    title: String,
    subtitle: String,
    icon: ImageVector,
    progress: Boolean,
    locked: Boolean,
    onClose: () -> Unit,
    actions: @Composable RowScope.() -> Unit = {},
    footer: @Composable RowScope.() -> Unit,
    content: @Composable () -> Unit,
) {
    val palette = LocalPalette.current
    val panel = panelColors()
    val border = palette.border.toComposeColor()
    Dialog(
        onDismissRequest = { if (!locked) onClose() },
        properties = DialogProperties(
            usePlatformDefaultWidth = false,
            decorFitsSystemWindows = false,
            dismissOnClickOutside = false,
        ),
    ) {
        MatchActivityWindow()
        Surface(Modifier.fillMaxSize(), color = panel.sheet) {
            Column(
                Modifier.fillMaxSize()
                    .windowInsetsPadding(WindowInsets.systemBars)
                    .imePadding()
                    .keepsTouches()
                    .background(palette.bg.toComposeColor()),
            ) {
                Row(
                    Modifier.fillMaxWidth().height(64.dp).background(panel.sheet).padding(horizontal = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    ScanIconButton(XnotesIcons.close, stringResource(R.string.close), enabled = !locked, onClick = onClose)
                    Box(
                        Modifier.padding(start = 2.dp).size(40.dp)
                            .clip(MaterialTheme.shapes.medium)
                            .background(palette.selectionBackground.toComposeColor()),
                        contentAlignment = Alignment.Center,
                    ) {
                        Icon(
                            icon, contentDescription = null,
                            tint = palette.selectionForeground.toComposeColor(),
                            modifier = Modifier.size(22.dp),
                        )
                    }
                    Column(Modifier.weight(1f).padding(start = 4.dp)) {
                        Text(
                            title,
                            color = palette.text.toComposeColor(),
                            fontSize = 18.sp,
                            fontWeight = FontWeight.SemiBold,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                        if (subtitle.isNotEmpty()) {
                            Text(
                                subtitle,
                                color = palette.textDim.toComposeColor(),
                                fontSize = 11.sp,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                    }
                    if (progress) {
                        CircularProgressIndicator(
                            modifier = Modifier.padding(horizontal = 4.dp).size(18.dp),
                            strokeWidth = 2.dp,
                            color = palette.accent.toComposeColor(),
                        )
                    }
                    actions()
                }
                Box(Modifier.fillMaxWidth().height(1.dp).background(border))
                Box(Modifier.weight(1f).fillMaxWidth()) { content() }
                Box(Modifier.fillMaxWidth().height(1.dp).background(border))
                Row(
                    Modifier.fillMaxWidth().background(panel.sheet).padding(horizontal = 12.dp, vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    content = footer,
                )
            }
        }
    }
}

/** A comfortable square icon button on the sheet, matching the dialog's card controls. */
@Composable
internal fun ScanIconButton(
    icon: ImageVector,
    description: String,
    enabled: Boolean = true,
    onClick: () -> Unit,
) {
    val palette = LocalPalette.current
    val shape = MaterialTheme.shapes.medium
    Box(
        Modifier.size(42.dp)
            .clip(shape)
            .background(panelColors().card)
            .border(1.dp, palette.border.toComposeColor(), shape)
            .clickable(enabled = enabled, role = Role.Button, onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        Icon(
            icon,
            contentDescription = description,
            tint = (if (enabled) palette.text else palette.disabled).toComposeColor(),
            modifier = Modifier.size(20.dp),
        )
    }
}

/** A Sponka dialog button with an optional icon and busy spinner, comfortable at 46 dp tall. */
@Composable
internal fun ScanButton(
    label: String,
    modifier: Modifier = Modifier,
    kind: ButtonKind = ButtonKind.PLAIN,
    enabled: Boolean = true,
    icon: ImageVector? = null,
    loading: Boolean = false,
    onClick: () -> Unit,
) {
    val palette = LocalPalette.current
    val card = panelColors().card
    val (fill, ink) = when {
        !enabled && !loading -> card to palette.disabled.toComposeColor()
        kind == ButtonKind.CONFIRM -> palette.accent.toComposeColor() to palette.onAccent.toComposeColor()
        kind == ButtonKind.CHOICE -> palette.selectionBackground.toComposeColor() to palette.selectionForeground.toComposeColor()
        kind == ButtonKind.DESTROY -> palette.danger.toComposeColor() to palette.materialColors.onError.toComposeColor()
        kind == ButtonKind.DISCARD -> card to palette.danger.toComposeColor()
        else -> card to palette.text.toComposeColor()
    }
    Box(
        modifier
            .height(46.dp)
            .clip(MaterialTheme.shapes.medium)
            .background(fill)
            .clickable(enabled = enabled && !loading, role = Role.Button, onClick = onClick)
            .padding(horizontal = 10.dp),
        contentAlignment = Alignment.Center,
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            if (loading) {
                CircularProgressIndicator(modifier = Modifier.size(16.dp), strokeWidth = 2.dp, color = ink)
            } else if (icon != null) {
                Icon(icon, contentDescription = null, tint = ink, modifier = Modifier.size(18.dp))
            }
            Text(
                label,
                color = ink,
                fontSize = 14.sp,
                fontWeight = FontWeight.Medium,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

/** A rounded Sponka sheet: the dialog's surface colour with its hairline border. */
@Composable
internal fun ScanSheet(
    modifier: Modifier = Modifier,
    padding: PaddingValues = PaddingValues(12.dp),
    content: @Composable ColumnScope.() -> Unit,
) {
    val shape = MaterialTheme.shapes.large
    Column(
        modifier
            .clip(shape)
            .background(panelColors().sheet)
            .border(1.dp, LocalPalette.current.border.toComposeColor(), shape)
            .padding(padding),
        verticalArrangement = Arrangement.spacedBy(10.dp),
        content = content,
    )
}

/** A titled sheet section, matching the heading and spacing of the Sponka dialogs. */
@Composable
internal fun ScanSection(
    title: String,
    modifier: Modifier = Modifier,
    icon: ImageVector? = null,
    action: (@Composable () -> Unit)? = null,
    content: @Composable ColumnScope.() -> Unit,
) {
    val palette = LocalPalette.current
    ScanSheet(modifier) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            if (icon != null) {
                Icon(icon, null, tint = palette.accent.toComposeColor(), modifier = Modifier.size(16.dp))
            }
            Text(
                title,
                color = palette.text.toComposeColor(),
                fontSize = 13.sp,
                fontWeight = FontWeight.SemiBold,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f),
            )
            action?.invoke()
        }
        content()
    }
}

/** The recessed preview well on a [ScanSheet], holding an image or corner editor. */
@Composable
internal fun ScanPreviewFrame(
    modifier: Modifier = Modifier,
    content: @Composable BoxScope.() -> Unit,
) {
    val shape = MaterialTheme.shapes.medium
    Box(
        modifier
            .clip(shape)
            .background(panelColors().card)
            .border(1.dp, LocalPalette.current.border.toComposeColor(), shape),
        contentAlignment = Alignment.Center,
        content = content,
    )
}

/** A preview sheet with its frame and optional hint line beneath. */
@Composable
internal fun ScanPreviewCard(
    modifier: Modifier = Modifier,
    hint: String? = null,
    content: @Composable () -> Unit,
) {
    ScanSheet(modifier, padding = PaddingValues(10.dp)) {
        ScanPreviewFrame(Modifier.fillMaxWidth().weight(1f)) { content() }
        if (hint != null) {
            Text(
                hint,
                color = LocalPalette.current.textDim.toComposeColor(),
                fontSize = 12.sp,
                lineHeight = 17.sp,
                modifier = Modifier.padding(horizontal = 4.dp),
            )
        }
    }
}

/**
 * Responsive capture workspace: the preview and control sections sit side by side when the window
 * has room in both directions, and stack above one another on portrait phones. The scrollable
 * control column keeps the preview in view while adjusting.
 */
@Composable
internal fun ScanStageHost(
    modifier: Modifier = Modifier,
    header: (@Composable () -> Unit)? = null,
    hint: String? = null,
    preview: @Composable () -> Unit,
    controls: @Composable () -> Unit,
) {
    BoxWithConstraints(modifier.fillMaxSize()) {
        val pad = if (maxWidth >= 600.dp) 16.dp else 12.dp
        val wide = scanWide(maxWidth, maxHeight)
        Column(Modifier.fillMaxSize().padding(pad)) {
            if (header != null) {
                header()
                Spacer(Modifier.height(10.dp))
            }
            if (wide) {
                Box(Modifier.fillMaxWidth().weight(1f), contentAlignment = Alignment.TopCenter) {
                    Row(
                        Modifier.widthIn(max = 1280.dp).fillMaxWidth().fillMaxHeight(),
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                    ) {
                        ScanPreviewCard(Modifier.weight(1.12f).fillMaxHeight(), hint, preview)
                        Column(
                            Modifier.weight(1f).fillMaxHeight().verticalScroll(rememberScrollState()),
                            verticalArrangement = Arrangement.spacedBy(12.dp),
                        ) {
                            controls()
                            Spacer(Modifier.height(4.dp))
                        }
                    }
                }
            } else {
                Column(
                    Modifier.fillMaxWidth().weight(1f),
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    ScanPreviewCard(Modifier.fillMaxWidth().weight(0.95f), hint, preview)
                    Column(
                        Modifier.fillMaxWidth().weight(1.15f).verticalScroll(rememberScrollState()),
                        verticalArrangement = Arrangement.spacedBy(12.dp),
                    ) {
                        controls()
                        Spacer(Modifier.height(4.dp))
                    }
                }
            }
        }
    }
}

/** Label and value over a comfortable slider, as on the Sponka panel cards. */
@Composable
internal fun ScanSlider(
    label: String,
    value: Float,
    valueText: String,
    range: ClosedFloatingPointRange<Float>,
    enabled: Boolean = true,
    onChange: (Float) -> Unit,
) {
    val palette = LocalPalette.current
    Column(Modifier.fillMaxWidth()) {
        Row(
            Modifier.fillMaxWidth().padding(horizontal = 2.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                label,
                color = (if (enabled) palette.text else palette.disabled).toComposeColor(),
                fontSize = 13.sp,
                modifier = Modifier.weight(1f),
            )
            Text(
                valueText,
                color = (if (enabled) palette.accent else palette.disabled).toComposeColor(),
                fontSize = 12.sp,
                fontWeight = FontWeight.Medium,
            )
        }
        Slider(
            value = value.coerceIn(range.start, range.endInclusive),
            onValueChange = onChange,
            valueRange = range,
            enabled = enabled,
            modifier = Modifier.fillMaxWidth().height(38.dp),
        )
    }
}

/** A full-row switch card with an optional hint inside it, so the whole row is an easy target. */
@Composable
internal fun ScanToggle(
    label: String,
    checked: Boolean,
    enabled: Boolean = true,
    hint: String? = null,
    onChange: (Boolean) -> Unit,
) {
    val palette = LocalPalette.current
    val shape = MaterialTheme.shapes.medium
    Column(
        Modifier.fillMaxWidth()
            .clip(shape)
            .background(panelColors().card)
            .clickable(enabled = enabled, role = Role.Switch) { onChange(!checked) }
            .padding(horizontal = 12.dp, vertical = 8.dp),
        verticalArrangement = Arrangement.spacedBy(2.dp),
    ) {
        Row(
            Modifier.fillMaxWidth().heightIn(min = 32.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                label,
                color = (if (enabled) palette.text else palette.disabled).toComposeColor(),
                fontSize = 14.sp,
                modifier = Modifier.weight(1f),
            )
            CompactSwitch(checked, enabled, onChange)
        }
        if (hint != null) {
            Text(
                hint,
                color = palette.textDim.toComposeColor(),
                fontSize = 11.sp,
                lineHeight = 15.sp,
                modifier = Modifier.padding(end = 46.dp),
            )
        }
    }
}

/** A comfortable choice chip on a sheet card: 38 dp tall, selected with the accent container. */
@Composable
internal fun ScanChoiceChip(
    label: String,
    selected: Boolean,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    onClick: () -> Unit,
) {
    val palette = LocalPalette.current
    val shape = MaterialTheme.shapes.small
    val fg = when {
        !enabled -> palette.disabled
        selected -> palette.selectionForeground
        else -> palette.text
    }.toComposeColor()
    Box(
        modifier.height(38.dp)
            .clip(shape)
            .background(if (selected) palette.selectionBackground.toComposeColor() else panelColors().card)
            .border(1.dp, (if (selected) palette.accent else palette.border).toComposeColor(), shape)
            .semantics { this.selected = selected }
            .clickable(enabled = enabled, role = Role.Button, onClick = onClick)
            .padding(horizontal = 12.dp),
        contentAlignment = Alignment.Center,
    ) {
        Text(label, color = fg, fontSize = 13.sp, fontWeight = if (selected) FontWeight.Medium else FontWeight.Normal, maxLines = 1)
    }
}

/** A 40 dp touch swatch with an accent selection ring and an inner bordered colour chip. */
@Composable
internal fun ScanSwatch(
    color: Color,
    selected: Boolean,
    description: String,
    onClick: () -> Unit,
) {
    val palette = LocalPalette.current
    Box(
        Modifier.size(40.dp)
            .clip(CircleShape)
            .semantics {
                contentDescription = description
                this.selected = selected
            }
            .clickable(role = Role.RadioButton, onClick = onClick)
            .then(if (selected) Modifier.border(2.dp, palette.accent.toComposeColor(), CircleShape) else Modifier)
            .padding(5.dp)
            .clip(CircleShape)
            .background(color)
            .border(1.dp, palette.border.toComposeColor(), CircleShape),
    )
}

/** A small group caption above controls on a sheet. */
@Composable
internal fun ScanCaption(text: String, modifier: Modifier = Modifier) {
    Text(
        text,
        color = LocalPalette.current.textDim.toComposeColor(),
        fontSize = 12.sp,
        fontWeight = FontWeight.Medium,
        modifier = modifier.padding(horizontal = 2.dp),
    )
}

/** A quiet hint under controls. */
@Composable
internal fun ScanHint(text: String, modifier: Modifier = Modifier) {
    Text(
        text,
        color = LocalPalette.current.textDim.toComposeColor(),
        fontSize = 12.sp,
        lineHeight = 17.sp,
        modifier = modifier.padding(horizontal = 4.dp),
    )
}

/** An inline error or status line in the sheet. */
@Composable
internal fun ScanInlineError(text: String, modifier: Modifier = Modifier) {
    val color = LocalPalette.current.danger.toComposeColor()
    Row(
        modifier.fillMaxWidth().padding(horizontal = 4.dp),
        verticalAlignment = Alignment.Top,
        horizontalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        Icon(XnotesIcons.info, null, tint = color, modifier = Modifier.padding(top = 1.dp).size(14.dp))
        Text(text, color = color, fontSize = 12.sp, lineHeight = 17.sp)
    }
}

/** Centered loading card for a screen that is decoding or waiting for its preview. */
@Composable
internal fun ScanLoadingState(modifier: Modifier = Modifier, text: String? = null) {
    val palette = LocalPalette.current
    Box(modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
        ScanSheet(Modifier.widthIn(max = 300.dp).fillMaxWidth(), padding = PaddingValues(20.dp)) {
            CircularProgressIndicator(
                modifier = Modifier.align(Alignment.CenterHorizontally).size(28.dp),
                strokeWidth = 3.dp,
                color = palette.accent.toComposeColor(),
            )
            if (text != null) {
                Text(
                    text,
                    color = palette.textDim.toComposeColor(),
                    fontSize = 13.sp,
                    lineHeight = 18.sp,
                    textAlign = TextAlign.Center,
                    modifier = Modifier.fillMaxWidth(),
                )
            }
        }
    }
}

/** Centered empty/error card with an optional action row, scrolling gracefully when space is short. */
@Composable
internal fun ScanMessageCard(
    text: String,
    modifier: Modifier = Modifier,
    detail: String? = null,
    danger: Boolean = false,
    icon: ImageVector? = null,
    actions: (@Composable () -> Unit)? = null,
) {
    val palette = LocalPalette.current
    val accent = palette.accent.toComposeColor()
    val dangerColor = palette.danger.toComposeColor()
    BoxWithConstraints(modifier.fillMaxWidth()) {
        val minHeight = maxHeight
        Column(
            Modifier.fillMaxWidth().heightIn(min = minHeight).verticalScroll(rememberScrollState()).padding(16.dp),
            verticalArrangement = Arrangement.Center,
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            ScanSheet(Modifier.widthIn(max = 420.dp).fillMaxWidth(), padding = PaddingValues(16.dp)) {
                Column(
                    Modifier.fillMaxWidth(),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    if (icon != null) {
                        Icon(
                            icon, contentDescription = null,
                            tint = if (danger) dangerColor else accent,
                            modifier = Modifier.size(26.dp),
                        )
                    }
                    Text(
                        text,
                        color = if (danger) dangerColor else palette.text.toComposeColor(),
                        fontSize = 15.sp,
                        fontWeight = FontWeight.Medium,
                        lineHeight = 21.sp,
                        textAlign = TextAlign.Center,
                    )
                    if (detail != null) {
                        Text(
                            detail,
                            color = if (danger) dangerColor else palette.textDim.toComposeColor(),
                            fontSize = 13.sp,
                            lineHeight = 19.sp,
                            textAlign = TextAlign.Center,
                        )
                    }
                    actions?.invoke()
                }
            }
        }
    }
}
