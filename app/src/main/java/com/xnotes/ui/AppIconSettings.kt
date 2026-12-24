package com.xnotes.ui

import android.content.Context
import android.net.Uri
import android.provider.OpenableColumns
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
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
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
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
import com.xnotes.platform.AppIconChoice
import com.xnotes.platform.AppIcons
import com.xnotes.platform.CustomAppIcon
import com.xnotes.platform.CustomAppIcons
import com.xnotes.ui.icons.XnotesIcons
import com.xnotes.ui.theme.LocalPalette
import com.xnotes.ui.theme.toComposeColor
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** Appearance → App icon: pick a built-in launcher alias or import/delete custom IconKitchen zips. */
@Composable
internal fun AppIconSettingsPage(editor: Editor, onBack: () -> Unit) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val palette = LocalPalette.current
    var selected by remember { mutableStateOf(AppIcons.currentChoice(context)) }
    val customs = remember(editor.appIconsVersion) { CustomAppIcons.list(context) }

    val importLauncher = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) {
            scope.launch {
                val name = withContext(Dispatchers.IO) { displayName(context, uri) }
                val bytes = withContext(Dispatchers.IO) {
                    runCatching { context.contentResolver.openInputStream(uri)?.use { it.readBytes() } }.getOrNull()
                }
                if (bytes == null || bytes.isEmpty()) {
                    editor.message = context.getString(R.string.app_icon_import_failed)
                } else {
                    editor.importAppIcon(bytes, name)
                }
            }
        }
    }

    fun choose(choice: AppIconChoice, offerShortcut: Boolean = true) {
        AppIcons.applyChoice(context, choice, offerShortcut = offerShortcut)
        selected = choice
        editor.appIconChanged()
    }

    fun deleteCustom(icon: CustomAppIcon) {
        val current = selected
        if (current is AppIconChoice.Custom && current.icon.id == icon.id) {
            val fallback = AppIconChoice.BuiltIn(AppIcons.current(context))
            AppIcons.applyChoice(context, fallback, offerShortcut = false)
            selected = fallback
            editor.appIconChanged()
        }
        editor.removeAppIcon(icon)
    }

    val builtIns = AppIcon.entries.map { AppIconChoice.BuiltIn(it) }
    val customChoices = customs.map { AppIconChoice.Custom(it) }
    PrefScroll("app_icons") {
        PrefPageTitle(stringResource(R.string.pref_app_icon), onBack)
        PrefCaption(stringResource(R.string.app_icon_built_in))
        PanelCard(padding = PaddingValues(12.dp)) {
            AppIconGrid(builtIns, selected, onPick = { choose(it) })
        }
        Spacer(Modifier.height(24.dp))
        PrefCaption(stringResource(R.string.app_icon_custom))
        Text(
            stringResource(R.string.app_icon_custom_hint),
            color = palette.textDim.toComposeColor(),
            fontSize = 12.5.sp,
            lineHeight = 17.sp,
            modifier = Modifier.padding(horizontal = 16.dp, vertical = 4.dp),
        )
        Spacer(Modifier.height(8.dp))
        PanelCard(padding = PaddingValues(12.dp)) {
            if (customChoices.isEmpty()) {
                Text(
                    stringResource(R.string.app_icon_empty),
                    color = palette.textDim.toComposeColor(),
                    fontSize = 13.sp,
                    modifier = Modifier.padding(horizontal = 4.dp, vertical = 8.dp),
                )
            } else {
                AppIconGrid(customChoices, selected, onPick = { choose(it) }, onDelete = ::deleteCustom)
            }
        }
        Spacer(Modifier.height(16.dp))
        PrefCard(
            listOf(
                PrefItem(stringResource(R.string.app_icon_import)) {
                    AddRow(stringResource(R.string.app_icon_import)) { importLauncher.launch(arrayOf("*/*")) }
                },
            ),
        )
    }
}

private fun displayName(context: Context, uri: Uri): String? = runCatching {
    context.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)
        ?.use { c -> if (c.moveToFirst()) c.getString(0) else null }
}.getOrNull()

@Composable
private fun AppIconGrid(
    items: List<AppIconChoice>,
    current: AppIconChoice,
    onPick: (AppIconChoice) -> Unit,
    onDelete: ((CustomAppIcon) -> Unit)? = null,
) {
    if (items.isEmpty()) return
    BoxWithConstraints(Modifier.fillMaxWidth()) {
        val cell = (maxWidth - 8.dp * 3) / 4
        val iconSize = (cell - 16.dp).coerceIn(36.dp, 64.dp)
        Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
            items.chunked(4).forEach { rowItems ->
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    rowItems.forEach { choice ->
                        AppIconTile(
                            choice = choice,
                            selected = choice == current,
                            iconSize = iconSize,
                            modifier = Modifier.weight(1f),
                            onClick = { onPick(choice) },
                            onDelete = if (choice is AppIconChoice.Custom) {
                                onDelete?.let { remove -> { remove(choice.icon) } }
                            } else null,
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
    choice: AppIconChoice,
    selected: Boolean,
    iconSize: Dp,
    modifier: Modifier = Modifier,
    onClick: () -> Unit,
    onDelete: (() -> Unit)? = null,
) {
    val palette = LocalPalette.current
    val shape = MaterialTheme.shapes.medium
    val label = when (choice) {
        is AppIconChoice.BuiltIn -> stringResource(choice.icon.label)
        is AppIconChoice.Custom -> choice.icon.name
    }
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
                AppIconImage(choice, iconSize, label)
            }
            if (onDelete != null) {
                val removeLabel = stringResource(R.string.app_icon_delete, label)
                Box(
                    Modifier
                        .align(Alignment.TopEnd)
                        .padding(3.dp)
                        .size(28.dp)
                        .clip(CircleShape)
                        .background(palette.menuBg.toComposeColor())
                        .border(1.dp, palette.border.toComposeColor(), CircleShape)
                        .clickable(role = Role.Button, onClick = onDelete),
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(
                        XnotesIcons.trash, removeLabel,
                        tint = palette.danger.toComposeColor(),
                        modifier = Modifier.size(14.dp),
                    )
                }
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
