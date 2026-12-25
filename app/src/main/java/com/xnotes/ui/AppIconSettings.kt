package com.xnotes.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.selection.selectable
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.xnotes.R
import com.xnotes.platform.AppIcon
import com.xnotes.platform.AppIcons
import com.xnotes.ui.theme.LocalPalette
import com.xnotes.ui.theme.toComposeColor

/** Appearance → App icon: choose among the built-in launcher aliases. */
@Composable
internal fun AppIconSettingsPage(editor: Editor, onBack: () -> Unit) {
    val context = LocalContext.current
    var selected by remember { mutableStateOf(AppIcons.current(context)) }
    fun choose(icon: AppIcon) {
        AppIcons.apply(context, icon)
        selected = icon
        editor.appIconChanged()
    }
    PrefScroll("app_icons") {
        PrefPageTitle(stringResource(R.string.pref_app_icon), onBack)
        PrefCaption(stringResource(R.string.app_icon_built_in))
        Box(Modifier.tutorialAnchor(editor, TutorialAnchor.PREFS_APP_ICON)) {
            PanelCard(padding = PaddingValues(12.dp)) {
                AppIconGrid(AppIcon.entries, selected, onPick = ::choose)
            }
        }
    }
}

@Composable
private fun AppIconGrid(
    items: List<AppIcon>,
    current: AppIcon,
    onPick: (AppIcon) -> Unit,
) {
    if (items.isEmpty()) return
    BoxWithConstraints(Modifier.fillMaxWidth()) {
        val cell = (maxWidth - 8.dp * 3) / 4
        val iconSize = (cell - 16.dp).coerceIn(36.dp, 64.dp)
        Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
            items.chunked(4).forEach { rowItems ->
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    rowItems.forEach { icon ->
                        AppIconTile(
                            icon = icon,
                            selected = icon == current,
                            iconSize = iconSize,
                            modifier = Modifier.weight(1f),
                            onClick = { onPick(icon) },
                        )
                    }
                    repeat(4 - rowItems.size) { Spacer(Modifier.weight(1f)) }
                }
            }
        }
    }
}

@Composable
private fun AppIconTile(
    icon: AppIcon,
    selected: Boolean,
    iconSize: Dp,
    modifier: Modifier = Modifier,
    onClick: () -> Unit,
) {
    val palette = LocalPalette.current
    val shape = MaterialTheme.shapes.medium
    val label = stringResource(icon.label)
    Column(modifier, horizontalAlignment = Alignment.CenterHorizontally) {
        Box(Modifier.fillMaxWidth().height(iconSize + 16.dp)) {
            Box(
                Modifier
                    .fillMaxSize()
                    .clip(shape)
                    .background(if (selected) palette.selectionBackground.toComposeColor() else panelColors().raised)
                    .border(1.dp, if (selected) palette.accent.toComposeColor() else palette.border.toComposeColor(), shape)
                    .selectable(selected, role = Role.RadioButton, onClick = onClick)
                    .padding(8.dp),
                contentAlignment = Alignment.Center,
            ) {
                AppIconImage(icon, iconSize, label)
            }
        }
        Spacer(Modifier.height(5.dp))
        Text(
            label,
            color = if (selected) palette.accent.toComposeColor() else palette.textDim.toComposeColor(),
            fontSize = 11.5.sp,
            fontWeight = if (selected) FontWeight.Medium else FontWeight.Normal,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            textAlign = TextAlign.Center,
            modifier = Modifier.fillMaxWidth(),
        )
    }
}
