package com.xnotes.python

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Refresh
import androidx.compose.material.icons.outlined.Search
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.DialogProperties
import com.xnotes.R
import com.xnotes.ui.ButtonKind
import com.xnotes.ui.DialogButton
import com.xnotes.ui.DialogButtons
import com.xnotes.ui.MathCard
import com.xnotes.ui.SheetDialog
import com.xnotes.ui.panelColors
import com.xnotes.ui.theme.LocalPalette
import com.xnotes.ui.theme.toComposeColor
import kotlinx.coroutines.launch
import java.util.Locale

private enum class PackageFilter { ALL, INSTALLED, UPDATES }

/**
 * The package manager screen: a searchable trusted catalog with install, update and uninstall
 * actions, live operation progress, and the always-available bundled scientific packages.
 */
@Composable
internal fun PythonPackagesDialog(onDismiss: () -> Unit) {
    val palette = LocalPalette.current
    val scope = rememberCoroutineScope()
    val snapshot by PythonPackageManager.snapshot.collectAsState()
    var query by remember { mutableStateOf("") }
    var filter by remember { mutableStateOf(PackageFilter.ALL) }

    LaunchedEffect(Unit) {
        if (!snapshot.refreshing) PythonPackageManager.refresh(force = false)
    }

    val installedCount = snapshot.entries.count { it.installed }
    val updatesCount = snapshot.entries.count { it.updateAvailable }
    val filtered = remember(snapshot.entries, query, filter) {
        val q = query.trim().lowercase()
        snapshot.entries.filter { entry ->
            val matchesFilter = when (filter) {
                PackageFilter.ALL -> true
                PackageFilter.INSTALLED -> entry.installed
                PackageFilter.UPDATES -> entry.updateAvailable
            }
            matchesFilter && (
                q.isEmpty() || entry.title.lowercase().contains(q) || entry.name.contains(q) ||
                    entry.importName.lowercase().contains(q) || entry.description.lowercase().contains(q)
                )
        }
    }

    SheetDialog(
        title = stringResource(R.string.python_packages_title),
        onDismiss = onDismiss,
        width = 760.dp,
        text = stringResource(R.string.python_packages_subtitle),
        properties = DialogProperties(usePlatformDefaultWidth = false),
        foot = {
            DialogButtons {
                DialogButton(stringResource(R.string.python_packages_close), onClick = onDismiss)
                DialogButton(
                    label = stringResource(R.string.python_packages_refresh),
                    enabled = !snapshot.refreshing && !snapshot.busy,
                    onClick = { scope.launch { PythonPackageManager.refresh(force = true) } },
                )
                if (updatesCount > 0) {
                    DialogButton(
                        label = stringResource(R.string.python_packages_update_all),
                        kind = ButtonKind.CONFIRM,
                        enabled = !snapshot.refreshing && !snapshot.busy,
                        onClick = { scope.launch { PythonPackageManager.updateAll() } },
                    )
                }
            }
        },
    ) {
        if (snapshot.status != null) {
            val tone = if (snapshot.statusError) palette.danger else palette.accent
            Row(
                Modifier.fillMaxWidth().clip(MaterialTheme.shapes.small)
                    .background(tone.toComposeColor().copy(alpha = 0.12f))
                    .border(1.dp, tone.toComposeColor().copy(alpha = 0.4f), MaterialTheme.shapes.small)
                    .padding(horizontal = 10.dp, vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                if (snapshot.refreshing || snapshot.busy) {
                    CircularProgressIndicator(Modifier.size(15.dp), strokeWidth = 2.dp, color = tone.toComposeColor())
                }
                Text(
                    snapshot.status ?: "",
                    color = if (snapshot.statusError) palette.danger.toComposeColor() else palette.text.toComposeColor(),
                    fontSize = 12.sp,
                    modifier = Modifier.weight(1f),
                )
            }
        } else if (snapshot.refreshing || snapshot.busy) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                CircularProgressIndicator(Modifier.size(15.dp), strokeWidth = 2.dp, color = palette.accent.toComposeColor())
                Text(stringResource(R.string.python_packages_busy), color = palette.textDim.toComposeColor(), fontSize = 12.sp)
            }
        }

        PackageSearchField(query = query, onQueryChange = { query = it })
        Row(
            Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(6.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            PackageFilterChip(stringResource(R.string.python_packages_all), snapshot.entries.size, filter == PackageFilter.ALL) { filter = PackageFilter.ALL }
            PackageFilterChip(stringResource(R.string.python_packages_installed), installedCount, filter == PackageFilter.INSTALLED) { filter = PackageFilter.INSTALLED }
            PackageFilterChip(stringResource(R.string.python_packages_updates), updatesCount, filter == PackageFilter.UPDATES) { filter = PackageFilter.UPDATES }
            if (!snapshot.refreshing && !snapshot.busy && snapshot.entries.none { !it.bundled && it.installed && it.updateAvailable } && updatesCount == 0 && filter == PackageFilter.UPDATES) {
                Text(stringResource(R.string.python_packages_no_updates), color = palette.textDim.toComposeColor(), fontSize = 11.sp)
            }
        }

        if (filtered.isEmpty()) {
            Text(
                stringResource(R.string.python_packages_empty),
                color = palette.textDim.toComposeColor(),
                fontSize = 12.sp,
                modifier = Modifier.padding(vertical = 16.dp),
            )
        } else {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                for (entry in filtered) {
                    PackageEntryCard(
                        entry = entry,
                        disabled = snapshot.busy || snapshot.refreshing,
                        onInstall = { scope.launch { PythonPackageManager.install(entry.title) } },
                        onUpdate = { scope.launch { PythonPackageManager.update(entry.title) } },
                        onUninstall = { scope.launch { PythonPackageManager.uninstall(entry.title) } },
                    )
                }
            }
        }
    }
}

@Composable
private fun PackageSearchField(query: String, onQueryChange: (String) -> Unit) {
    val palette = LocalPalette.current
    val shape = MaterialTheme.shapes.small
    Row(
        Modifier.fillMaxWidth().clip(shape).background(panelColors().well)
            .border(1.dp, palette.border.toComposeColor(), shape)
            .padding(horizontal = 10.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Icon(Icons.Outlined.Search, null, tint = palette.textDim.toComposeColor(), modifier = Modifier.size(17.dp))
        Box(Modifier.weight(1f)) {
            if (query.isEmpty()) {
                Text(stringResource(R.string.python_packages_search), color = palette.textDim.toComposeColor().copy(alpha = 0.75f), fontSize = 13.sp)
            }
            BasicTextField(
                value = query,
                onValueChange = onQueryChange,
                singleLine = true,
                textStyle = TextStyle(color = palette.text.toComposeColor(), fontSize = 13.sp),
                cursorBrush = SolidColor(palette.accent.toComposeColor()),
                keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.None),
                modifier = Modifier.fillMaxWidth(),
            )
        }
        if (query.isNotEmpty()) {
            Text("×", color = palette.textDim.toComposeColor(), fontSize = 16.sp, modifier = Modifier.clickable { onQueryChange("") })
        }
    }
}

@Composable
private fun PackageFilterChip(label: String, count: Int, selected: Boolean, onClick: () -> Unit) {
    val palette = LocalPalette.current
    val shape = RoundedCornerShape(50)
    val bg = if (selected) palette.selectionBackground.toComposeColor() else panelColors().card
    val ink = if (selected) palette.selectionForeground.toComposeColor() else palette.text.toComposeColor()
    Text(
        "$label  $count",
        color = ink,
        fontSize = 11.sp,
        fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal,
        modifier = Modifier.clip(shape).background(bg)
            .border(1.dp, palette.border.toComposeColor(), shape)
            .clickable(role = Role.Button, onClick = onClick)
            .padding(horizontal = 10.dp, vertical = 6.dp),
    )
}

@Composable
private fun PackageEntryCard(
    entry: PythonPackageEntry,
    disabled: Boolean,
    onInstall: () -> Unit,
    onUpdate: () -> Unit,
    onUninstall: () -> Unit,
) {
    val palette = LocalPalette.current
    val shape = MaterialTheme.shapes.medium
    Column(
        Modifier.fillMaxWidth().clip(shape).background(panelColors().card)
            .border(1.dp, if (entry.updateAvailable) palette.accent.toComposeColor().copy(alpha = 0.65f) else palette.border.toComposeColor(), shape)
            .padding(10.dp),
        verticalArrangement = Arrangement.spacedBy(5.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            Text(
                entry.title,
                color = palette.text.toComposeColor(),
                fontSize = 14.sp,
                fontWeight = FontWeight.SemiBold,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f, fill = false),
            )
            Text(
                "import ${entry.importName}",
                color = palette.textDim.toComposeColor(),
                fontSize = 10.sp,
                fontFamily = FontFamily.Monospace,
                maxLines = 1,
            )
            Spacer(Modifier.weight(1f))
            when {
                entry.bundled -> PackageBadge(stringResource(R.string.python_packages_bundled), palette.accent, filled = false)
                entry.updateAvailable -> PackageBadge(stringResource(R.string.python_packages_update_available), palette.accent, filled = true)
                entry.installed -> PackageBadge(stringResource(R.string.python_packages_installed_badge), palette.accent, filled = false)
                else -> Unit
            }
        }
        if (entry.description.isNotBlank()) {
            Text(
                entry.description,
                color = palette.textDim.toComposeColor(),
                fontSize = 11.sp,
                lineHeight = 15.sp,
                maxLines = 3,
                overflow = TextOverflow.Ellipsis,
            )
        }
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            val versionText = when {
                entry.bundled -> entry.version.orEmpty()
                entry.installed -> entry.version.orEmpty()
                entry.latestVersion != null -> stringResource(R.string.python_packages_latest, entry.latestVersion)
                else -> stringResource(R.string.python_packages_not_installed)
            }
            Text(versionText, color = palette.textDim.toComposeColor(), fontSize = 10.sp, fontFamily = FontFamily.Monospace)
            if (entry.sizeBytes > 0 && !entry.installed) {
                Text(formatPackageBytes(entry.sizeBytes), color = palette.textDim.toComposeColor(), fontSize = 10.sp, fontFamily = FontFamily.Monospace)
            }
            if (entry.requires.isNotEmpty()) {
                Text(
                    stringResource(R.string.python_packages_requires, entry.requires.joinToString(", ")),
                    color = palette.textDim.toComposeColor(),
                    fontSize = 10.sp,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f),
                )
            }
        }
        if (!entry.bundled) {
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
                if (!entry.installed) {
                    PackageActionButton(
                        label = stringResource(R.string.python_packages_install),
                        enabled = entry.trusted && !disabled,
                        kind = ButtonKind.CONFIRM,
                        onClick = onInstall,
                    )
                } else {
                    if (entry.updateAvailable) {
                        PackageActionButton(
                            label = stringResource(R.string.python_packages_update),
                            enabled = !disabled,
                            kind = ButtonKind.CONFIRM,
                            onClick = onUpdate,
                        )
                    }
                    PackageActionButton(
                        label = stringResource(R.string.python_packages_uninstall),
                        enabled = !disabled,
                        kind = ButtonKind.DISCARD,
                        onClick = onUninstall,
                    )
                }
                if (!entry.metadataLoaded && !entry.installed) {
                    Text(stringResource(R.string.python_packages_offline), color = palette.textDim.toComposeColor(), fontSize = 10.sp, modifier = Modifier.weight(1f))
                }
            }
        }
    }
}

@Composable
private fun PackageBadge(text: String, color: com.xnotes.core.model.Rgba, filled: Boolean) {
    val shape = RoundedCornerShape(50)
    val c = color.toComposeColor()
    Text(
        text,
        color = if (filled) Color.White else c,
        fontSize = 9.sp,
        fontWeight = FontWeight.SemiBold,
        modifier = Modifier.clip(shape)
            .background(if (filled) c else c.copy(alpha = 0.12f))
            .border(1.dp, c.copy(alpha = 0.5f), shape)
            .padding(horizontal = 7.dp, vertical = 3.dp),
    )
}

@Composable
private fun PackageActionButton(label: String, enabled: Boolean, kind: ButtonKind, onClick: () -> Unit) {
    val palette = LocalPalette.current
    val fill = when {
        !enabled -> panelColors().well
        kind == ButtonKind.CONFIRM -> palette.accent.toComposeColor()
        kind == ButtonKind.DISCARD -> panelColors().well
        else -> panelColors().well
    }
    val ink = when {
        !enabled -> palette.disabled.toComposeColor()
        kind == ButtonKind.CONFIRM -> palette.onAccent.toComposeColor()
        kind == ButtonKind.DISCARD -> palette.danger.toComposeColor()
        else -> palette.text.toComposeColor()
    }
    Box(
        Modifier.heightIn(min = 34.dp).clip(MaterialTheme.shapes.small).background(fill)
            .border(1.dp, if (kind == ButtonKind.DISCARD && enabled) palette.danger.toComposeColor().copy(alpha = 0.5f) else palette.border.toComposeColor(), MaterialTheme.shapes.small)
            .clickable(enabled = enabled, role = Role.Button, onClick = onClick)
            .padding(horizontal = 12.dp, vertical = 7.dp),
        contentAlignment = Alignment.Center,
    ) {
        Text(label, color = ink, fontSize = 11.sp, fontWeight = FontWeight.Medium, maxLines = 1)
    }
}

private fun formatPackageBytes(bytes: Long): String = when {
    bytes < 1024 -> "$bytes B"
    bytes < 1024 * 1024 -> String.format(Locale.US, "%.1f KB", bytes / 1024.0)
    else -> String.format(Locale.US, "%.1f MB", bytes / (1024.0 * 1024.0))
}
