package com.xnotes.ui

import android.content.ContentResolver
import android.net.Uri
import android.provider.OpenableColumns
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Icon
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.xnotes.R
import com.xnotes.core.geometry.Pt
import com.xnotes.core.model.BrowserAnchorItem
import com.xnotes.core.model.Orientation
import com.xnotes.core.model.PageSize
import com.xnotes.core.model.PageSizeChoice
import com.xnotes.core.model.Rgba
import com.xnotes.ui.icons.XnotesIcons
import com.xnotes.ui.theme.LocalPalette
import com.xnotes.ui.theme.toComposeColor
import java.io.ByteArrayOutputStream
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** Background swatches offered for an HTML browser icon. */
private val HTML_BACKGROUNDS = listOf(
    Rgba(255, 255, 255, 255),
    Rgba(245, 246, 248, 255),
    Rgba(255, 248, 225, 255),
    Rgba(232, 244, 253, 255),
    Rgba(232, 245, 233, 255),
    Rgba(28, 32, 40, 255),
)

/**
 * Unified Insert HTML modal, matching the app's sheet-dialog styling. The user chooses whether the
 * HTML becomes a dedicated interactive page or a canvas browser icon, edits the HTML source, and
 * configures page proportions or icon name/colors plus the shared sandboxed network/storage policy.
 */
@Composable
internal fun HtmlInsertDialog(
    editor: Editor,
    afterPage: Int,
    atContent: Pt?,
    onDismiss: () -> Unit,
) {
    val palette = LocalPalette.current
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    editor.prefsVersion
    val prefs = editor.preferences
    val globalOffline = prefs.browserOfflineOnly
    val globalPrivate = prefs.browserPrivateMode
    val pageAllowed = !editor.canvasOpen

    var mode by remember { mutableIntStateOf(if (pageAllowed) 0 else 1) } // 0 page, 1 icon
    var name by remember { mutableStateOf(BrowserAnchorItem.DEFAULT_TITLE) }
    var iconColorIndex by remember { mutableIntStateOf(0) }
    var htmlColorIndex by remember { mutableIntStateOf(0) }
    var source by remember { mutableStateOf("") }
    var loadedTitle by remember { mutableStateOf("") }
    var zipUri by remember { mutableStateOf<Uri?>(null) }
    var zipName by remember { mutableStateOf("") }
    var pageSize by remember {
        mutableStateOf(prefs.defaultPageSize.takeIf { it != PageSize.CUSTOM } ?: PageSize.A4)
    }
    var orientation by remember { mutableStateOf(prefs.defaultPageOrientation) }
    var allowNetwork by remember { mutableStateOf(false) }
    var allowStorage by remember { mutableStateOf(false) }
    var busy by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }

    val canSubmit = !busy && if (mode == 0) (zipUri != null || source.isNotBlank()) else source.isNotBlank()

    fun loadPicked(uri: Uri) {
        scope.launch {
            busy = true
            error = null
            try {
                val display = displayNameOf(context.contentResolver, uri) ?: "page.html"
                if (display.endsWith(".zip", ignoreCase = true)) {
                    if (mode == 0) {
                        zipUri = uri
                        zipName = display
                        source = ""
                        loadedTitle = display.substringBeforeLast('.').replace('_', ' ').trim().take(80)
                    } else {
                        error = context.getString(R.string.html_insert_zip_icon_error)
                    }
                    return@launch
                }
                val maxBytes = if (mode == 0) 1_000_000 else BrowserAnchorItem.MAX_HTML_CHARS
                val text = withContext(Dispatchers.IO) {
                    runCatching { readBoundedText(context.contentResolver, uri, maxBytes) }.getOrNull()
                }
                if (text == null) {
                    error = context.getString(R.string.html_insert_read_failed)
                    return@launch
                }
                source = text
                zipUri = null
                zipName = ""
                val stem = display.substringBeforeLast('.').replace('_', ' ').trim().take(48)
                loadedTitle = stem.take(80)
                if (mode == 1 && (name.isBlank() || name == BrowserAnchorItem.DEFAULT_TITLE)) {
                    name = stem.ifBlank { BrowserAnchorItem.DEFAULT_TITLE }
                }
            } finally {
                busy = false
            }
        }
    }

    val fileLauncher = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) loadPicked(uri)
    }

    fun submit() {
        if (!canSubmit) return
        val useZip = mode == 0 && zipUri != null
        val text = source
        val chosenSize = PageSizeChoice(pageSize, orientation, prefs.customPageWidthMm, prefs.customPageHeightMm)
        val network = allowNetwork && !globalOffline
        val storage = allowStorage && !globalPrivate
        busy = true
        error = null
        scope.launch {
            try {
                val ok = if (mode == 0) {
                    if (useZip) {
                        editor.insertHtmlPage(zipUri!!, zipName, afterPage, network, chosenSize)
                    } else {
                        val title = loadedTitle.ifBlank {
                            extractHtmlTitle(text).ifBlank { context.getString(R.string.html_insert_default_page_title) }
                        }
                        editor.insertHtmlPageFromSource(text, title, afterPage, chosenSize, network) != null
                    }
                } else {
                    val cleanName = name.trim().take(48).ifBlank { BrowserAnchorItem.DEFAULT_TITLE }
                    val colors = BrowserAnchorItem.PALETTE
                    editor.insertBrowserAnchor(
                        atContent = atContent,
                        title = cleanName,
                        html = text,
                        color = colors[iconColorIndex.coerceIn(colors.indices)],
                        htmlColor = HTML_BACKGROUNDS[htmlColorIndex.coerceIn(HTML_BACKGROUNDS.indices)],
                        allowNetwork = network,
                        allowStorage = storage,
                    ) != null
                }
                if (ok) {
                    busy = false
                    onDismiss()
                } else {
                    error = context.getString(if (mode == 0) R.string.html_import_failed else R.string.html_shortcut_failed)
                    busy = false
                }
            } catch (_: Throwable) {
                error = context.getString(if (mode == 0) R.string.html_import_failed else R.string.html_shortcut_failed)
                busy = false
            }
        }
    }

    SheetDialog(
        title = stringResource(R.string.html_insert_title),
        text = stringResource(R.string.html_insert_intro),
        onDismiss = { if (!busy) onDismiss() },
        width = 380.dp,
        gap = 10.dp,
        foot = {
            DialogButtons {
                DialogButton(stringResource(R.string.cancel), enabled = !busy, onClick = onDismiss)
                DialogButton(stringResource(R.string.html_insert_action), kind = ButtonKind.CONFIRM, enabled = canSubmit) { submit() }
            }
        },
    ) {
        Column(Modifier.padding(horizontal = 4.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
                PanelChip(
                    stringResource(R.string.html_insert_mode_page),
                    selected = mode == 0,
                    icon = XnotesIcons.page,
                    enabled = pageAllowed && !busy,
                ) {
                    mode = 0
                }
                PanelChip(
                    stringResource(R.string.html_insert_mode_icon),
                    selected = mode == 1,
                    icon = XnotesIcons.globe,
                    enabled = !busy,
                ) {
                    mode = 1
                    zipUri = null
                    zipName = ""
                }
            }
            if (!pageAllowed) {
                Text(
                    stringResource(R.string.html_insert_page_needs_paged_note),
                    color = palette.textDim.toComposeColor(),
                    fontSize = 11.5.sp,
                    modifier = Modifier.padding(horizontal = 6.dp),
                )
            }

            if (mode == 1) {
                DialogField(
                    name,
                    { name = it.take(48) },
                    label = stringResource(R.string.html_insert_name),
                    enabled = !busy,
                    onEscape = { if (!busy) onDismiss() },
                )
                HtmlSwatchPanel(
                    label = stringResource(R.string.html_insert_icon_colour),
                    colors = BrowserAnchorItem.PALETTE,
                    selectedIndex = iconColorIndex,
                    enabled = !busy,
                    onSelect = { iconColorIndex = it },
                )
                HtmlSwatchPanel(
                    label = stringResource(R.string.html_insert_html_colour),
                    colors = HTML_BACKGROUNDS,
                    selectedIndex = htmlColorIndex,
                    enabled = !busy,
                    onSelect = { htmlColorIndex = it },
                )
            } else {
                PanelCard(padding = PaddingValues(14.dp)) {
                    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        Text(
                            stringResource(R.string.html_insert_page_layout),
                            color = palette.text.toComposeColor(),
                            fontSize = 13.sp,
                            fontWeight = FontWeight.Medium,
                        )
                        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                            Text(
                                stringResource(R.string.html_insert_page_proportions),
                                color = palette.text.toComposeColor(),
                                fontSize = 13.sp,
                                modifier = Modifier.weight(1f),
                            )
                            val sizeOptions = PageSize.entries.filter { it != PageSize.CUSTOM }.map { it.name to pageSizeLabel(it) }
                            OptionDropdown(sizeOptions, pageSize.name) { id ->
                                pageSize = PageSize.fromName(id).takeIf { it != PageSize.CUSTOM } ?: PageSize.A4
                            }
                        }
                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            Text(
                                stringResource(R.string.html_insert_page_orientation),
                                color = palette.text.toComposeColor(),
                                fontSize = 13.sp,
                                modifier = Modifier.weight(1f),
                            )
                            PanelChip(
                                stringResource(R.string.orientation_portrait),
                                selected = orientation == Orientation.PORTRAIT,
                                enabled = !busy,
                            ) { orientation = Orientation.PORTRAIT }
                            PanelChip(
                                stringResource(R.string.orientation_landscape),
                                selected = orientation == Orientation.LANDSCAPE,
                                enabled = !busy,
                            ) { orientation = Orientation.LANDSCAPE }
                        }
                    }
                }
            }

            PanelCard(padding = PaddingValues(horizontal = 14.dp, vertical = 10.dp)) {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    HtmlSwitchRow(
                        title = stringResource(R.string.html_insert_allow_network),
                        desc = stringResource(if (globalOffline) R.string.html_insert_blocked_offline else R.string.html_insert_allow_network_hint),
                        checked = allowNetwork && !globalOffline,
                        enabled = !globalOffline && !busy,
                        onChange = { allowNetwork = it },
                    )
                    if (mode == 1) {
                        HtmlSwitchRow(
                            title = stringResource(R.string.html_insert_allow_storage),
                            desc = stringResource(if (globalPrivate) R.string.html_insert_blocked_private else R.string.html_insert_allow_storage_hint),
                            checked = allowStorage && !globalPrivate,
                            enabled = !globalPrivate && !busy,
                            onChange = { allowStorage = it },
                        )
                    }
                }
            }

            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(
                    stringResource(R.string.html_insert_code),
                    color = palette.text.toComposeColor(),
                    fontSize = 13.sp,
                    fontWeight = FontWeight.Medium,
                    modifier = Modifier.weight(1f),
                )
                PanelChip(
                    stringResource(R.string.html_insert_load_file),
                    icon = XnotesIcons.folder,
                    enabled = !busy,
                ) { fileLauncher.launch(arrayOf("text/html", "application/xhtml+xml", "application/zip", "*/*")) }
            }
            if (zipUri != null) {
                PanelCard(padding = PaddingValues(14.dp)) {
                    Text(
                        stringResource(R.string.html_insert_zip_loaded, zipName),
                        color = palette.text.toComposeColor(),
                        fontSize = 13.sp,
                    )
                }
            } else {
                HtmlCodeField(value = source, onValueChange = {
                    source = it.take(1_000_000)
                    zipUri = null
                    zipName = ""
                    error = null
                }, placeholder = stringResource(R.string.html_insert_code_placeholder), enabled = !busy)
            }
            error?.let {
                Text(it, color = palette.danger.toComposeColor(), fontSize = 12.sp, modifier = Modifier.padding(horizontal = 4.dp))
            }
        }
    }
}

@Composable
private fun HtmlSwatchPanel(
    label: String,
    colors: List<Rgba>,
    selectedIndex: Int,
    enabled: Boolean,
    onSelect: (Int) -> Unit,
) {
    val palette = LocalPalette.current
    PanelCard(padding = PaddingValues(14.dp)) {
        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Text(label, color = palette.text.toComposeColor(), fontSize = 13.sp, fontWeight = FontWeight.Medium)
            Row(
                Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                for ((index, color) in colors.withIndex()) {
                    HtmlColorSwatch(color = color, active = index == selectedIndex, enabled = enabled) { onSelect(index) }
                }
            }
        }
    }
}

@Composable
private fun HtmlColorSwatch(color: Rgba, active: Boolean, enabled: Boolean, onClick: () -> Unit) {
    val palette = LocalPalette.current
    val fill = color.toComposeColor()
    val check = (if (color.luminance() > 0.72) Rgba(35, 35, 35, 255) else Rgba(245, 245, 245, 255)).toComposeColor()
    Box(
        Modifier
            .size(34.dp)
            .clip(CircleShape)
            .then(if (active) Modifier.border(2.dp, palette.accent.toComposeColor(), CircleShape) else Modifier)
            .padding(4.dp)
            .clip(CircleShape)
            .background(fill)
            .border(1.dp, palette.border.toComposeColor(), CircleShape)
            .semantics {
                selected = active
                contentDescription = Rgba.toHex(color)
            }
            .clickable(enabled = enabled, role = Role.Button, onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        if (active) Icon(XnotesIcons.check, null, tint = check, modifier = Modifier.size(16.dp))
    }
}

@Composable
private fun HtmlSwitchRow(
    title: String,
    desc: String,
    checked: Boolean,
    enabled: Boolean,
    onChange: (Boolean) -> Unit,
) {
    val palette = LocalPalette.current
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp), modifier = Modifier.fillMaxWidth()) {
        Switch(checked = checked, enabled = enabled, onCheckedChange = onChange)
        Column(Modifier.weight(1f)) {
            Text(
                title,
                color = (if (enabled) palette.text else palette.disabled).toComposeColor(),
                fontSize = 13.5.sp,
                fontWeight = FontWeight.Medium,
            )
            Text(desc, color = palette.textDim.toComposeColor(), fontSize = 11.5.sp)
        }
    }
}

@Composable
private fun HtmlCodeField(
    value: String,
    onValueChange: (String) -> Unit,
    placeholder: String,
    enabled: Boolean,
) {
    val palette = LocalPalette.current
    val shape = RoundedCornerShape(8.dp)
    Box(
        Modifier
            .fillMaxWidth()
            .heightIn(min = 150.dp, max = 240.dp)
            .clip(shape)
            .background(palette.surface.toComposeColor())
            .border(1.dp, palette.border.toComposeColor(), shape),
    ) {
        if (value.isEmpty()) {
            Text(
                placeholder,
                color = palette.textDim.toComposeColor(),
                fontSize = 12.sp,
                fontFamily = FontFamily.Monospace,
                modifier = Modifier.padding(10.dp),
            )
        }
        BasicTextField(
            value = value,
            onValueChange = onValueChange,
            enabled = enabled,
            textStyle = TextStyle(
                color = palette.text.toComposeColor(),
                fontSize = 12.5.sp,
                lineHeight = 17.sp,
                fontFamily = FontFamily.Monospace,
            ),
            cursorBrush = SolidColor(palette.accent.toComposeColor()),
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(min = 150.dp, max = 240.dp)
                .verticalScroll(rememberScrollState())
                .padding(10.dp),
        )
    }
}

private fun displayNameOf(resolver: ContentResolver, uri: Uri): String? = runCatching {
    resolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { c ->
        if (c.moveToFirst()) c.getString(0) else null
    }
}.getOrNull()?.takeIf { it.isNotBlank() }

private fun readBoundedText(resolver: ContentResolver, uri: Uri, maxBytes: Int): String? {
    val input = resolver.openInputStream(uri) ?: return null
    return input.use { stream ->
        val out = ByteArrayOutputStream()
        val buf = ByteArray(8192)
        var total = 0
        while (true) {
            val n = stream.read(buf)
            if (n < 0) break
            total += n
            if (total > maxBytes) return null
            out.write(buf, 0, n)
        }
        val bytes = out.toByteArray()
        if (bytes.size >= 2 && bytes[0] == 'P'.code.toByte() && bytes[1] == 'K'.code.toByte()) return null
        String(bytes, Charsets.UTF_8)
    }
}

private fun extractHtmlTitle(html: String): String {
    val match = Regex("(?is)<title[^>]*>(.*?)</title>").find(html) ?: return ""
    return match.groupValues[1]
        .replace(Regex("(?s)<[^>]+>"), " ")
        .replace(Regex("\\s+"), " ")
        .trim()
        .take(80)
}
