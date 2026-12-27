package com.xnotes.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.xnotes.ui.theme.LocalPalette
import com.xnotes.ui.theme.toComposeColor

/**
 * Full-screen Sponka sheet: the same rounded sheet surface, border and padding as the app's
 * dialogs (such as Create encrypted folder), so panel screens read as one family.
 */
@Composable
internal fun SponkaSheetPane(
    modifier: Modifier = Modifier,
    maxWidth: Dp? = 760.dp,
    framed: Boolean = true,
    content: @Composable ColumnScope.() -> Unit,
) {
    val palette = LocalPalette.current
    val shape = MaterialTheme.shapes.large
    Box(modifier.fillMaxSize(), contentAlignment = Alignment.TopCenter) {
        Column(
            Modifier
                .fillMaxHeight()
                .then(if (maxWidth != null) Modifier.widthIn(max = maxWidth) else Modifier)
                .fillMaxWidth()
                .then(
                    if (framed) Modifier.clip(shape).background(panelColors().sheet)
                        .border(1.dp, palette.border.toComposeColor(), shape)
                    else Modifier,
                )
                .padding(12.dp),
            content = content,
        )
    }
}

/** Sheet heading with an optional accent icon, supporting text and trailing control. */
@Composable
internal fun SponkaPaneHeader(
    title: String,
    modifier: Modifier = Modifier,
    subtitle: String? = null,
    icon: ImageVector? = null,
    trailing: @Composable RowScope.() -> Unit = {},
) {
    val palette = LocalPalette.current
    Row(
        modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        if (icon != null) {
            Box(
                Modifier.size(36.dp).clip(MaterialTheme.shapes.medium)
                    .background(palette.selectionBackground.toComposeColor()),
                contentAlignment = Alignment.Center,
            ) {
                Icon(icon, null, tint = palette.selectionForeground.toComposeColor(), modifier = Modifier.size(19.dp))
            }
        }
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
            Text(
                title,
                color = palette.text.toComposeColor(),
                fontSize = 18.sp,
                fontWeight = FontWeight.Medium,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            if (!subtitle.isNullOrBlank()) {
                Text(
                    subtitle,
                    color = palette.textDim.toComposeColor(),
                    fontSize = 12.sp,
                    lineHeight = 17.sp,
                )
            }
        }
        trailing()
    }
}

/** A group label inside a Sponka card, with an optional accent icon at its start. */
@Composable
internal fun SponkaSectionLabel(text: String, icon: ImageVector? = null, trailing: @Composable RowScope.() -> Unit = {}) {
    val palette = LocalPalette.current
    Row(
        Modifier.fillMaxWidth().padding(start = 2.dp, end = 2.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        if (icon != null) Icon(icon, null, tint = palette.accent.toComposeColor(), modifier = Modifier.size(16.dp))
        Text(
            text,
            color = palette.text.toComposeColor(),
            fontSize = 13.sp,
            fontWeight = FontWeight.Medium,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f),
        )
        trailing()
    }
}

/** A Sponka sheet action button (same fill/ink/radius as dialog buttons), with an optional icon. */
@Composable
internal fun SponkaButton(
    label: String,
    modifier: Modifier = Modifier,
    kind: ButtonKind = ButtonKind.PLAIN,
    enabled: Boolean = true,
    icon: ImageVector? = null,
    onClick: () -> Unit,
) {
    val palette = LocalPalette.current
    val card = panelColors().card
    val (fill, ink) = when {
        !enabled -> card to palette.disabled.toComposeColor()
        kind == ButtonKind.CONFIRM -> palette.accent.toComposeColor() to palette.onAccent.toComposeColor()
        kind == ButtonKind.CHOICE -> palette.selectionBackground.toComposeColor() to palette.selectionForeground.toComposeColor()
        kind == ButtonKind.DESTROY -> palette.danger.toComposeColor() to palette.materialColors.onError.toComposeColor()
        kind == ButtonKind.DISCARD -> card to palette.danger.toComposeColor()
        else -> card to palette.text.toComposeColor()
    }
    val shape = MaterialTheme.shapes.medium
    Box(
        modifier
            .height(44.dp)
            .clip(shape)
            .background(fill)
            .border(if (kind == ButtonKind.PLAIN) 1.dp else 0.dp, palette.border.toComposeColor(), shape)
            .clickable(enabled = enabled, role = Role.Button, onClick = onClick)
            .padding(horizontal = 12.dp),
        contentAlignment = Alignment.Center,
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(7.dp),
        ) {
            if (icon != null) Icon(icon, null, tint = ink, modifier = Modifier.size(17.dp))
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

/** Small status dot used by sheet cards. */
@Composable
internal fun SponkaDot(active: Boolean) {
    val palette = LocalPalette.current
    val c = if (active) palette.accent else palette.textDim
    Box(
        Modifier.size(9.dp).clip(androidx.compose.foundation.shape.CircleShape)
            .background(c.toComposeColor()),
    )
}

/** A card in a Sponka sheet with a labelled section and consistent inset controls. */
@Composable
internal fun SponkaSectionCard(
    title: String,
    icon: ImageVector? = null,
    padding: PaddingValues = PaddingValues(12.dp),
    trailing: @Composable RowScope.() -> Unit = {},
    content: @Composable ColumnScope.() -> Unit,
) {
    PanelCard(padding = padding) {
        Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            SponkaSectionLabel(title, icon, trailing)
            content()
        }
    }
}
