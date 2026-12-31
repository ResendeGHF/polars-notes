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
import androidx.compose.runtime.LaunchedEffect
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
import com.xnotes.core.model.Page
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
    editingPage: Page? = null,
    editingIcon: BrowserAnchorItem? = null,
) {
    val palette = LocalPalette.current
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    editor.prefsVersion
    val prefs = editor.preferences
    val globalOffline = prefs.browserOfflineOnly
    val globalPrivate = prefs.browserPrivateMode
    val pageAllowed = !editor.canvasOpen || editingPage != null
    val editing = editingPage != null || editingIcon != null
    val initialChoice = remember(editingPage, prefs.defaultPageSize, prefs.defaultPageOrientation) {
        if (editingPage != null) {
            PageSizeChoice.of(editingPage.width, editingPage.height, editor.state.document.dpi)
        } else {
            PageSizeChoice(prefs.defaultPageSize, prefs.defaultPageOrientation, prefs.customPageWidthMm, prefs.customPageHeightMm)
        }
    }

    var mode by remember(editingPage, editingIcon) {
        mutableIntStateOf(if (editingPage != null) 0 else if (editingIcon != null || !pageAllowed) 1 else 0)
    } // 0 page, 1 icon
    var name by remember(editingPage, editingIcon) {
        mutableStateOf(
            when {
                editingIcon != null -> editingIcon.title
                editingPage != null -> editingPage.htmlPage?.title.orEmpty()
                else -> BrowserAnchorItem.DEFAULT_TITLE
            },
        )
    }
    var iconColorIndex by remember(editingIcon) {
        mutableIntStateOf(editingIcon?.color?.let { BrowserAnchorItem.PALETTE.indexOf(it) }?.takeIf { it >= 0 } ?: 0)
    }
    var htmlColorIndex by remember(editingIcon) {
        mutableIntStateOf(editingIcon?.htmlColor?.let { HTML_BACKGROUNDS.indexOf(it) }?.takeIf { it >= 0 } ?: 0)
    }
    var source by remember(editingPage, editingIcon) { mutableStateOf(editingIcon?.html.orEmpty()) }
    var loadingSource by remember(editingPage, editingIcon) { mutableStateOf(editingPage != null) }
    LaunchedEffect(editingPage, editingIcon) {
        if (editingPage != null) {
            source = withContext(Dispatchers.IO) { editor.readHtmlSource(editingPage) }.orEmpty()
        } else if (editingIcon != null) {
            source = editingIcon.html
        }
        loadingSource = false
    }
    var loadedTitle by remember { mutableStateOf(editingPage?.htmlPage?.title.orEmpty()) }
    var zipUri by remember { mutableStateOf<Uri?>(null) }
    var zipName by remember { mutableStateOf("") }
    var pageSize by remember(editingPage) { mutableStateOf(initialChoice.size) }
    var orientation by remember(editingPage) { mutableStateOf(initialChoice.orientation) }
    var layoutChanged by remember(editingPage) { mutableStateOf(false) }
    var allowNetwork by remember(editingPage, editingIcon) {
        mutableStateOf(editingIcon?.allowNetwork ?: editingPage?.htmlPage?.allowNetwork ?: false)
    }
    var allowStorage by remember(editingIcon) { mutableStateOf(editingIcon?.allowStorage ?: false) }
    var busy by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }

    val canSubmit = !busy && !loadingSource && if (mode == 0) (zipUri != null || source.isNotBlank()) else source.isNotBlank()

    fun loadPicked(uri: Uri) {
        scope.launch {
            busy = true
            error = null
            try {
                val display = displayNameOf(context.contentResolver, uri) ?: "page.html"
                if (display.endsWith(".zip", ignoreCase = true)) {
                    if (mode == 0 && editingPage == null) {
                        zipUri = uri
                        zipName = display
                        source = ""
                        loadedTitle = display.substringBeforeLast('.').replace('_', ' ').trim().take(80)
                    } else {
                        error = context.getString(
                            if (editingPage != null) R.string.html_edit_zip_unsupported else R.string.html_insert_zip_icon_error,
                        )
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
                if (mode == 1 && editingIcon == null && (name.isBlank() || name == BrowserAnchorItem.DEFAULT_TITLE)) {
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
        val useZip = mode == 0 && zipUri != null && editingPage == null
        val text = source
        val customW = if (editingPage != null && initialChoice.size == PageSize.CUSTOM) initialChoice.customWidthMm else prefs.customPageWidthMm
        val customH = if (editingPage != null && initialChoice.size == PageSize.CUSTOM) initialChoice.customHeightMm else prefs.customPageHeightMm
        val chosenSize = PageSizeChoice(pageSize, orientation, customW, customH)
        busy = true
        error = null
        scope.launch {
            try {
                val ok: Boolean
                if (editingIcon != null) {
                    val cleanName = name.trim().take(48).ifBlank { BrowserAnchorItem.DEFAULT_TITLE }
                    val colors = BrowserAnchorItem.PALETTE
                    ok = editor.updateBrowserAnchor(
                        item = editingIcon,
                        title = cleanName,
                        html = text,
                        color = colors[iconColorIndex.coerceIn(colors.indices)],
                        htmlColor = HTML_BACKGROUNDS[htmlColorIndex.coerceIn(HTML_BACKGROUNDS.indices)],
                        allowNetwork = allowNetwork,
                        allowStorage = allowStorage,
                    )
                } else if (editingPage != null) {
                    val title = name.trim().ifBlank {
                        loadedTitle.ifBlank {
                            extractHtmlTitle(text).ifBlank { context.getString(R.string.html_insert_default_page_title) }
                        }
                    }
                    ok = editor.updateHtmlPage(
                        page = editingPage,
                        title = title,
                        source = text,
                        allowNetwork = allowNetwork,
                        pageSize = if (layoutChanged) chosenSize else null,
                    )
                } else if (mode == 0) {
                    ok = if (useZip) {
                        editor.insertHtmlPage(zipUri!!, zipName, afterPage, allowNetwork, chosenSize)
                    } else {
                        val title = loadedTitle.ifBlank {
                            extractHtmlTitle(text).ifBlank { context.getString(R.string.html_insert_default_page_title) }
                        }
                        editor.insertHtmlPageFromSource(text, title, afterPage, chosenSize, allowNetwork) != null
                    }
                } else {
                    val cleanName = name.trim().take(48).ifBlank { BrowserAnchorItem.DEFAULT_TITLE }
                    val colors = BrowserAnchorItem.PALETTE
                    ok = editor.insertBrowserAnchor(
                        atContent = atContent,
                        title = cleanName,
                        html = text,
                        color = colors[iconColorIndex.coerceIn(colors.indices)],
                        htmlColor = HTML_BACKGROUNDS[htmlColorIndex.coerceIn(HTML_BACKGROUNDS.indices)],
                        allowNetwork = allowNetwork,
                        allowStorage = allowStorage,
                    ) != null
                }
                if (ok) {
                    busy = false
                    onDismiss()
                } else {
                    error = context.getString(
                        when {
                            editingIcon != null || (mode == 1 && editingPage == null) -> R.string.html_shortcut_failed
                            else -> R.string.html_import_failed
                        },
                    )
                    busy = false
                }
            } catch (_: Throwable) {
                error = context.getString(
                    when {
                        editingIcon != null || (mode == 1 && editingPage == null) -> R.string.html_shortcut_failed
                        else -> R.string.html_import_failed
                    },
                )
                busy = false
            }
        }
    }

    SheetDialog(
        title = stringResource(if (editing) R.string.html_edit_title else R.string.html_insert_title),
        text = stringResource(if (editing) R.string.html_edit_intro else R.string.html_insert_intro),
        onDismiss = { if (!busy) onDismiss() },
        width = 380.dp,
        gap = 10.dp,
        foot = {
            DialogButtons {
                DialogButton(stringResource(R.string.cancel), enabled = !busy, onClick = onDismiss)
                DialogButton(
                    stringResource(if (editing) R.string.save else R.string.html_insert_action),
                    kind = ButtonKind.CONFIRM,
                    enabled = canSubmit,
                ) { submit() }
            }
        },
    ) {
        Column(Modifier.padding(horizontal = 4.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            if (!editing) {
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
                if (editingPage != null) {
                    DialogField(
                        name,
                        { name = it.take(80) },
                        label = stringResource(R.string.html_page_title),
                        enabled = !busy,
                        onEscape = { if (!busy) onDismiss() },
                    )
                }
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
                            val sizeOptions = PageSize.entries
                                .filter { editingPage != null || it != PageSize.CUSTOM }
                                .map { it.name to pageSizeLabel(it) }
                            OptionDropdown(sizeOptions, pageSize.name) { id ->
                                pageSize = PageSize.fromName(id).takeIf { editingPage != null || it != PageSize.CUSTOM }
                                    ?: PageSize.A4
                                layoutChanged = true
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
                            ) { orientation = Orientation.PORTRAIT; layoutChanged = true }
                            PanelChip(
                                stringResource(R.string.orientation_landscape),
                                selected = orientation == Orientation.LANDSCAPE,
                                enabled = !busy,
                            ) { orientation = Orientation.LANDSCAPE; layoutChanged = true }
                        }
                    }
                }
            }

            PanelCard(padding = PaddingValues(horizontal = 14.dp, vertical = 10.dp)) {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    HtmlSwitchRow(
                        title = stringResource(R.string.html_insert_allow_network),
                        desc = stringResource(if (globalOffline) R.string.html_insert_blocked_offline else R.string.html_insert_allow_network_hint),
                        checked = allowNetwork,
                        enabled = !globalOffline && !busy,
                        onChange = { allowNetwork = it },
                    )
                    if (mode == 1) {
                        HtmlSwitchRow(
                            title = stringResource(R.string.html_insert_allow_storage),
                            desc = stringResource(if (globalPrivate) R.string.html_insert_blocked_private else R.string.html_insert_allow_storage_hint),
                            checked = allowStorage,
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
                    enabled = !busy && !loadingSource,
                ) { fileLauncher.launch(arrayOf("text/html", "application/xhtml+xml", "application/zip", "*/*")) }
            }
            if (loadingSource) {
                PanelCard(padding = PaddingValues(14.dp)) {
                    Text(stringResource(R.string.loading), color = palette.textDim.toComposeColor(), fontSize = 13.sp)
                }
            } else if (zipUri != null) {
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


/** Hosts the unified HTML modal in edit mode for an existing HTML page or browser icon. */
@Composable
internal fun HtmlEditHost(editor: Editor) {
    val request = editor.htmlEditRequest ?: return
    HtmlInsertDialog(
        editor = editor,
        afterPage = 0,
        atContent = null,
        onDismiss = { editor.closeHtmlEditor() },
        editingPage = request.page,
        editingIcon = request.icon,
    )
}
