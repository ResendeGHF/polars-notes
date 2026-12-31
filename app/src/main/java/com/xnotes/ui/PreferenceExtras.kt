package com.xnotes.ui

import android.os.Build
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Checkbox
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Slider
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.key
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import com.xnotes.core.shapes.ConnectorPresets
import com.xnotes.core.shapes.ShapePresets
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.xnotes.R
import com.xnotes.canvas.StylusCalibrator
import com.xnotes.core.geometry.Pt
import com.xnotes.core.model.Orientation
import com.xnotes.core.model.PageSize
import com.xnotes.core.model.Rgba
import com.xnotes.settings.ExplorerLayout
import com.xnotes.core.util.NameTemplate
import com.xnotes.platform.MathLlm
import com.xnotes.platform.MathModel
import com.xnotes.platform.MathOcr
import com.xnotes.platform.MathOcrManifest
import com.xnotes.settings.Preferences
import com.xnotes.settings.MaterialStyle
import com.xnotes.settings.CornerStyle
import com.xnotes.settings.MaterialColourMode
import com.xnotes.settings.SwatchRole
import com.xnotes.ui.icons.XnotesIcons
import com.xnotes.ui.theme.LocalPalette
import com.xnotes.ui.theme.toComposeColor
import kotlin.math.roundToInt
import kotlinx.coroutines.launch

/** One-tap filename templates offered beside the free-text field. */
private val NAME_TEMPLATE_PRESETS = listOf(
    NameTemplate.DEFAULT,
    "note_YYYY-MM-DD",
    "note_YYYY-MM-DD_HH-mm",
)
private val penButtonOptions = listOf("eraser" to R.string.tool_eraser, "pan" to R.string.tool_pan, "select" to R.string.tool_select, "none" to R.string.none)
private val tapGestureOptions = listOf(
    "none" to R.string.none,
    "undo" to R.string.undo,
    "redo" to R.string.redo,
    "toggle_pan" to R.string.toggle_pan,
    "toggle_eraser" to R.string.toggle_eraser,
    "toggle_lasso" to R.string.toggle_lasso,
    "toggle_previous" to R.string.toggle_previous,
    "tool_settings" to R.string.open_tool_settings,
)


/** Pick the handwriting language and download or delete its model; downloaded ones get a check. */
@Composable
private fun HandwritingLanguageControls(selected: String, onSelect: (String) -> Unit) {
    val palette = LocalPalette.current
    val scope = androidx.compose.runtime.rememberCoroutineScope()
    var downloaded by remember { mutableStateOf(emptySet<String>()) }
    var busy by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }
    fun act(action: () -> Unit) {
        busy = true
        error = null
        scope.launch {
            kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
                runCatching(action).onFailure { error = it.message ?: it.toString() }
                runCatching { com.xnotes.platform.HandwritingOcr.downloadedLanguages() }.onSuccess { downloaded = it }
            }
            busy = false
        }
    }
    LaunchedEffect(Unit) { act {} }
    val tags = com.xnotes.platform.HandwritingOcr.LANGUAGES.let { if (selected in it) it else listOf(selected) + it }
    val options = tags.map {
        val locale = java.util.Locale.forLanguageTag(it)
        it to locale.getDisplayName(java.util.Locale.ENGLISH).replaceFirstChar(Char::titlecase)
    }
    if (options.isEmpty()) return
    val isDownloaded = selected in downloaded
    Row(verticalAlignment = Alignment.CenterVertically) {
        OptionDropdown(options, selected, downloaded, onSelect)
        TextButton(enabled = !busy && !isDownloaded, onClick = { act { com.xnotes.platform.HandwritingOcr.ensureModelDownloaded(selected) } }) {
            Text(stringResource(if (busy) R.string.working else R.string.download), fontSize = 13.sp)
        }
        TextButton(enabled = !busy && isDownloaded, onClick = { act { com.xnotes.platform.HandwritingOcr.deleteModel(selected) } }) {
            Text(stringResource(R.string.delete), fontSize = 13.sp)
        }
    }
    error?.let { Text(stringResource(R.string.failed_reason, it), color = palette.danger.toComposeColor(), fontSize = 12.sp) }
}

/** Stylus parallax correction: guided calibration plus manual fine-tune, applied live to pen input. */
@Composable
private fun StylusCalibrationSettings(prefs: Preferences, update: (Preferences) -> Unit) {
    val palette = LocalPalette.current
    var calibrating by remember { mutableStateOf(false) }
    var testStrokes by remember { mutableStateOf(listOf<List<Offset>>()) }
    fun round1(v: Float): Double =
        (v * 10f).roundToInt() / 10.0
    FieldLabel(stringResource(R.string.pref_stylus_calibrate))
    Text(
        stringResource(R.string.pref_stylus_calibrate_help),
        color = palette.textDim.toComposeColor(),
        fontSize = 12.sp,
    )
    Text(
        stringResource(
            R.string.pref_stylus_offset,
            String.format(java.util.Locale.US, "%+.1f", prefs.stylusOffsetXDp),
            String.format(java.util.Locale.US, "%+.1f", prefs.stylusOffsetYDp),
        ),
        color = palette.text.toComposeColor(),
        fontSize = 13.sp,
    )
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        TextButton(onClick = { calibrating = true }) { Text(stringResource(R.string.stylus_calibrate_now), fontSize = 13.sp) }
        TextButton(
            enabled = prefs.stylusOffsetXDp != 0.0 || prefs.stylusOffsetYDp != 0.0,
            onClick = { update(prefs.copy(stylusOffsetXDp = 0.0, stylusOffsetYDp = 0.0)) },
        ) { Text(stringResource(R.string.stylus_calibrate_reset), fontSize = 13.sp) }
    }
    FieldLabel(
        stringResource(
            R.string.pref_stylus_offset_x,
            String.format(java.util.Locale.US, "%+.1f", prefs.stylusOffsetXDp),
        ),
    )
    Slider(
        value = prefs.stylusOffsetXDp.toFloat().coerceIn(-StylusCalibrator.TUNE_RANGE_DP.toFloat(), StylusCalibrator.TUNE_RANGE_DP.toFloat()),
        onValueChange = {
            update(prefs.copy(stylusOffsetXDp = round1(it).coerceIn(-StylusCalibrator.MAX_OFFSET_DP, StylusCalibrator.MAX_OFFSET_DP)))
        },
        valueRange = -StylusCalibrator.TUNE_RANGE_DP.toFloat()..StylusCalibrator.TUNE_RANGE_DP.toFloat(),
        modifier = Modifier.width(280.dp),
    )
    FieldLabel(
        stringResource(
            R.string.pref_stylus_offset_y,
            String.format(java.util.Locale.US, "%+.1f", prefs.stylusOffsetYDp),
        ),
    )
    Slider(
        value = prefs.stylusOffsetYDp.toFloat().coerceIn(-StylusCalibrator.TUNE_RANGE_DP.toFloat(), StylusCalibrator.TUNE_RANGE_DP.toFloat()),
        onValueChange = {
            update(prefs.copy(stylusOffsetYDp = round1(it).coerceIn(-StylusCalibrator.MAX_OFFSET_DP, StylusCalibrator.MAX_OFFSET_DP)))
        },
        valueRange = -StylusCalibrator.TUNE_RANGE_DP.toFloat()..StylusCalibrator.TUNE_RANGE_DP.toFloat(),
        modifier = Modifier.width(280.dp),
    )
    Text(
        stringResource(R.string.stylus_calibrate_test_help),
        color = palette.textDim.toComposeColor(),
        fontSize = 12.sp,
    )
    StylusTestPad(
        offsetDp = Pt(prefs.stylusOffsetXDp, prefs.stylusOffsetYDp),
        strokes = testStrokes,
        onStrokes = { testStrokes = it },
        modifier = Modifier.fillMaxWidth().height(160.dp),
    )
    Row {
        Spacer(Modifier.weight(1f))
        TextButton(onClick = { testStrokes = emptyList() }) { Text(stringResource(R.string.clear), fontSize = 13.sp) }
    }
    if (calibrating) {
        StylusCalibrationDialog(
            onApply = { x, y -> update(prefs.copy(stylusOffsetXDp = x, stylusOffsetYDp = y)) },
            onDismiss = { calibrating = false },
        )
    }
}

/**
 * Pick the handwritten-maths recognizer, download/delete an on-device model, or configure a
 * custom OpenAI-compatible LLM API. TexTeller 3.0 is the default; the built-in structural pass
 * remains the fallback whenever the selected model is not installed/configured.
 */
@Composable
private fun MathAddonControls(prefs: Preferences, update: (Preferences) -> Unit) {
    val context = LocalContext.current
    val palette = LocalPalette.current
    val scope = androidx.compose.runtime.rememberCoroutineScope()
    LaunchedEffect(Unit) { MathOcr.refresh(context) }
    val states by MathOcr.states.collectAsState()
    var confirmDelete by remember { mutableStateOf(false) }
    val selected = MathOcrManifest.normalizeId(prefs.mathOcrModel)
    val custom = selected == MathOcrManifest.CUSTOM_LLM
    val model = MathOcrManifest.model(selected) ?: MathOcrManifest.MODELS.first()
    val state = if (custom) MathOcr.State.Missing else states[model.id] ?: MathOcr.State.Missing
    val installedIds = MathOcrManifest.MODELS.filter { states[it.id] == MathOcr.State.Installed }.map { it.id }.toSet()
    val busy = states.any { (id, st) -> st is MathOcr.State.Downloading && id != model.id }
    val sizeMb = model.downloadBytes / 1_000_000
    Text(
        stringResource(R.string.pref_math_ocr_help),
        color = palette.textDim.toComposeColor(),
        fontSize = 12.sp,
    )
    val defaultLabel = stringResource(R.string.math_model_default)
    val options = MathOcrManifest.MODELS.map { m ->
        m.id to "${m.name} ${m.version}" + if (m.id == MathOcrManifest.DEFAULT_MODEL) " ($defaultLabel)" else ""
    } + (MathOcrManifest.CUSTOM_LLM to stringResource(R.string.math_llm_option))
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        OptionDropdown(options, selected, installedIds) { id -> update(prefs.copy(mathOcrModel = id)) }
        when (state) {
            MathOcr.State.Installed -> Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Text(stringResource(R.string.pref_math_ocr_downloaded), color = palette.textDim.toComposeColor(), fontSize = 12.sp)
                TextButton(onClick = { confirmDelete = true }) { Text(stringResource(R.string.delete), fontSize = 13.sp) }
            }
            MathOcr.State.Missing -> if (!custom) {
                Row {
                    TextButton(
                        onClick = { MathOcr.startDownload(context, model.id) },
                        enabled = !busy,
                    ) { Text(stringResource(R.string.pref_math_ocr_download, sizeMb), fontSize = 13.sp) }
                }
            }
            else -> Unit
        }
    }
    when (val s = state) {
        is MathOcr.State.Downloading -> {
            Column {
                LinearProgressIndicator(progress = { s.done.toFloat() / s.total }, modifier = Modifier.fillMaxWidth())
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        stringResource(R.string.pref_math_ocr_progress, s.done / 1_000_000, s.total / 1_000_000),
                        color = palette.text.toComposeColor(),
                        fontSize = 12.sp,
                    )
                    TextButton(onClick = { MathOcr.cancelDownload(context) }) { Text(stringResource(R.string.cancel), fontSize = 13.sp) }
                }
            }
        }
        is MathOcr.State.Failed -> {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(
                    stringResource(R.string.pref_math_ocr_download_failed, s.message),
                    color = palette.danger.toComposeColor(),
                    fontSize = 12.sp,
                    modifier = Modifier.weight(1f),
                )
                TextButton(
                    onClick = { MathOcr.startDownload(context, model.id) },
                    enabled = !busy,
                ) { Text(stringResource(R.string.pref_math_ocr_retry), fontSize = 13.sp) }
            }
        }
        else -> Unit
    }
    if (custom) {
        MathLlmControls(prefs, update, scope)
    } else {
        MathModelInfo(model)
    }
    if (confirmDelete) {
        AlertDialog(
            onDismissRequest = { confirmDelete = false },
            title = { Text(stringResource(R.string.pref_math_ocr_delete_title)) },
            text = { Text(stringResource(R.string.pref_math_ocr_delete_body, sizeMb)) },
            confirmButton = {
                TextButton(onClick = {
                    MathOcr.delete(context, model.id)
                    confirmDelete = false
                }) { Text(stringResource(R.string.delete)) }
            },
            dismissButton = { TextButton(onClick = { confirmDelete = false }) { Text(stringResource(R.string.cancel)) } },
        )
    }
}

@Composable
private fun MathModelInfo(model: MathModel) {
    val palette = LocalPalette.current
    val uriHandler = LocalUriHandler.current
    val desc = when (model.id) {
        MathOcrManifest.TEXT_TELLER -> stringResource(R.string.math_model_desc_texteller)
        MathOcrManifest.PIX2TEXT -> stringResource(R.string.math_model_desc_pix2text)
        MathOcrManifest.PP_FORMULANET -> stringResource(R.string.math_model_desc_pp)
        else -> model.description
    }
    val trained = when (model.id) {
        MathOcrManifest.TEXT_TELLER -> stringResource(R.string.math_model_trained_texteller)
        MathOcrManifest.PIX2TEXT -> stringResource(R.string.math_model_trained_pix2text)
        MathOcrManifest.PP_FORMULANET -> stringResource(R.string.math_model_trained_pp)
        else -> model.trainedOn
    }
    fun gb(mb: Int) = String.format(java.util.Locale.US, "%.1f", mb / 1024.0)
    fun secs(s: Double) = String.format(java.util.Locale.US, "%.1f", s)
    Column(verticalArrangement = Arrangement.spacedBy(3.dp)) {
        InfoLine(desc, palette.text.toComposeColor())
        InfoLine(stringResource(R.string.math_model_trained_on, trained))
        InfoLine(stringResource(R.string.math_model_license, model.license))
        InfoLine(stringResource(R.string.math_model_size, model.downloadBytes / 1_000_000))
        InfoLine(stringResource(R.string.math_model_specs, gb(model.recommendedRamMb), gb(model.minRamMb), secs(model.avgSeconds)))
        Row {
            Text("- ", color = palette.textDim.toComposeColor(), fontSize = 12.sp)
            Text(
                "${stringResource(R.string.math_model_website)}: ${model.website.removePrefix("https://")}",
                color = palette.accent.toComposeColor(),
                fontSize = 12.sp,
                modifier = Modifier.clickable { runCatching { uriHandler.openUri(model.website) } },
            )
        }
    }
}

@Composable
private fun InfoLine(text: String, color: Color = LocalPalette.current.textDim.toComposeColor()) {
    Row {
        Text("- ", color = LocalPalette.current.textDim.toComposeColor(), fontSize = 12.sp)
        Text(text, color = color, fontSize = 12.sp)
    }
}

@Composable
private fun MathLlmControls(
    prefs: Preferences,
    update: (Preferences) -> Unit,
    scope: kotlinx.coroutines.CoroutineScope,
) {
    val context = LocalContext.current
    val palette = LocalPalette.current
    var key by remember { mutableStateOf(MathLlm.key(context)) }
    var testing by remember { mutableStateOf(false) }
    var result by remember { mutableStateOf<Pair<Boolean, String>?>(null) }
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Text(
            stringResource(R.string.math_llm_description),
            color = palette.text.toComposeColor(),
            fontSize = 12.sp,
        )
        DialogField(
            value = prefs.mathLlmUrl,
            onValueChange = { update(prefs.copy(mathLlmUrl = it.trim())) },
            label = stringResource(R.string.math_llm_url),
            placeholder = "https://api.openai.com/v1",
            keyboardType = KeyboardType.Uri,
        )
        Text(
            stringResource(R.string.math_llm_url_hint),
            color = palette.textDim.toComposeColor(),
            fontSize = 11.sp,
        )
        if (MathLlm.insecure(prefs.mathLlmUrl)) {
            Text(stringResource(R.string.math_llm_insecure), color = palette.danger.toComposeColor(), fontSize = 12.sp)
        }
        DialogField(
            value = key,
            onValueChange = {
                key = it
                MathLlm.setKey(context, it)
            },
            label = stringResource(R.string.math_llm_key),
            placeholder = stringResource(R.string.math_llm_key_hint),
            keyboardType = KeyboardType.Password,
            visualTransformation = PasswordVisualTransformation(),
        )
        DialogField(
            value = prefs.mathLlmModel,
            onValueChange = { update(prefs.copy(mathLlmModel = it.trim())) },
            label = stringResource(R.string.math_llm_model),
            placeholder = "gpt-4o-mini",
            keyboardType = KeyboardType.Text,
        )
        DialogField(
            value = prefs.mathLlmPrompt,
            onValueChange = { update(prefs.copy(mathLlmPrompt = it)) },
            label = stringResource(R.string.math_llm_prompt),
            placeholder = MathLlm.DEFAULT_PROMPT,
            lines = 3,
            keyboardType = KeyboardType.Text,
        )
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            TextButton(
                enabled = !testing && prefs.mathLlmUrl.isNotBlank() && prefs.mathLlmModel.isNotBlank(),
                onClick = {
                    testing = true
                    result = null
                    val testPrefs = prefs
                    scope.launch {
                        result = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
                            runCatching { MathLlm.recognizePng(context, MathLlm.samplePng(), testPrefs) }
                                .fold({ true to it }, { false to (it.message ?: it.javaClass.simpleName) })
                        }
                        testing = false
                    }
                },
            ) {
                Text(
                    stringResource(if (testing) R.string.math_llm_testing else R.string.math_llm_test),
                    fontSize = 13.sp,
                )
            }
            if (prefs.mathLlmPrompt.isNotEmpty()) {
                TextButton(onClick = { update(prefs.copy(mathLlmPrompt = "")) }) {
                    Text(stringResource(R.string.math_llm_prompt_reset), fontSize = 13.sp)
                }
            }
        }
        result?.let { (ok, text) ->
            Text(
                if (ok) stringResource(R.string.math_llm_test_ok, text) else stringResource(R.string.math_llm_test_failed, text),
                color = if (ok) palette.text.toComposeColor() else palette.danger.toComposeColor(),
                fontSize = 12.sp,
            )
        }
        Text(
            stringResource(R.string.math_llm_privacy),
            color = palette.textDim.toComposeColor(),
            fontSize = 11.sp,
        )
    }
}

/** Export every setting to a zip, or adopt one, for a new device or a fresh install. */
@Composable
private fun BackupSection(editor: Editor) {
    val palette = LocalPalette.current
    val context = androidx.compose.ui.platform.LocalContext.current
    val scope = androidx.compose.runtime.rememberCoroutineScope()
    var confirmImport by remember { mutableStateOf<android.net.Uri?>(null) }
    val exportLauncher = androidx.activity.compose.rememberLauncherForActivityResult(
        androidx.activity.result.contract.ActivityResultContracts.CreateDocument("application/zip"),
    ) { uri ->
        if (uri == null) return@rememberLauncherForActivityResult
        scope.launch {
            val ok = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
                runCatching { context.contentResolver.openOutputStream(uri, "wt")?.use { editor.exportSettings(it) } != null }.getOrDefault(false)
            }
            editor.message = context.getString(if (ok) R.string.settings_exported else R.string.err_export_settings)
        }
    }
    val importLauncher = androidx.activity.compose.rememberLauncherForActivityResult(
        androidx.activity.result.contract.ActivityResultContracts.OpenDocument(),
    ) { uri -> confirmImport = uri }
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        SectionTitle(stringResource(R.string.pref_backup))
        Text(stringResource(R.string.pref_backup_help), color = palette.textDim.toComposeColor(), fontSize = 12.sp)
        Row {
            TextButton(onClick = { exportLauncher.launch("notes-settings.zip") }) { Text(stringResource(R.string.export_settings), fontSize = 13.sp) }
            TextButton(onClick = { importLauncher.launch(arrayOf("application/zip", "application/octet-stream")) }) { Text(stringResource(R.string.import_settings), fontSize = 13.sp) }
        }
    }
    confirmImport?.let { uri ->
        androidx.compose.material3.AlertDialog(
            onDismissRequest = { confirmImport = null },
            title = { Text(stringResource(R.string.import_settings)) },
            text = { Text(stringResource(R.string.import_settings_confirm)) },
            confirmButton = {
                TextButton(onClick = {
                    confirmImport = null
                    scope.launch {
                        val ok = runCatching {
                            kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) { context.contentResolver.openInputStream(uri) }
                                ?.use { editor.importSettings(it) } ?: false
                        }.getOrDefault(false)
                        editor.message = context.getString(if (ok) R.string.settings_imported else R.string.err_import_settings)
                    }
                }) { Text(stringResource(R.string.replace)) }
            },
            dismissButton = { TextButton(onClick = { confirmImport = null }) { Text(stringResource(R.string.cancel)) } },
        )
    }
}

/** The content y the sections panel marks the section above. */
internal fun sectionLine(scroll: Int, maxScroll: Int, height: Float, top: Float): Float =
    scroll + top + (height - top - (maxScroll - scroll)).coerceAtLeast(0f)

/** The scroll at which [sectionLine] reaches a section starting at [y]: [y] itself, or less near the end. */
internal fun scrollForSection(y: Int, maxScroll: Int, height: Float, top: Float): Int =
    if (maxScroll - y >= height - top) y
    else ((y + maxScroll - height + top) / 2f).roundToInt().coerceIn(0, maxScroll)

@Composable
private fun SectionTitle(text: String) {
    Text(text, color = LocalPalette.current.text.toComposeColor(), fontWeight = FontWeight.Bold, fontSize = 15.sp)
}

@Composable
private fun FieldLabel(text: String) {
    Text(text, color = LocalPalette.current.accent.toComposeColor(), fontSize = 13.sp)
}


/** A chip that toggles membership, marked with a check when on; padded like [Chip] so both are one height. */
@Composable
internal fun CheckChip(label: String, on: Boolean, onClick: () -> Unit) {
    val palette = LocalPalette.current
    val fg = (if (on) palette.selectionForeground else palette.text).toComposeColor()
    Row(
        Modifier
            .clip(MaterialTheme.shapes.small)
            .background(if (on) palette.selectionBackground.toComposeColor() else palette.surface.toComposeColor())
            .border(1.dp, if (on) palette.accent.toComposeColor() else palette.border.toComposeColor(), MaterialTheme.shapes.small)
            .semantics { this.selected = on }
            .clickable(onClick = onClick)
            .padding(start = 8.dp, end = 12.dp, top = 6.dp, bottom = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        Icon(
            if (on) XnotesIcons.check else XnotesIcons.plus, null,
            tint = (if (on) palette.selectionForeground else palette.textDim).toComposeColor(),
            modifier = Modifier.size(16.dp),
        )
        Text(label, color = fg, fontSize = 14.sp, maxLines = 1, softWrap = false)
    }
}

@Composable
private fun Chip(label: String, selected: Boolean, onClick: () -> Unit) {
    val palette = LocalPalette.current
    Box(
        Modifier
            .clip(MaterialTheme.shapes.small)
            .background(if (selected) palette.selectionBackground.toComposeColor() else palette.surface.toComposeColor())
            .border(1.dp, if (selected) palette.accent.toComposeColor() else palette.border.toComposeColor(), MaterialTheme.shapes.small)
            .semantics { this.selected = selected }
            .clickable(onClick = onClick)
            .padding(horizontal = 12.dp, vertical = 6.dp),
    ) {
        Text(
            label,
            color = if (selected) palette.selectionForeground.toComposeColor() else palette.text.toComposeColor(),
            fontSize = 14.sp,
            maxLines = 1,
            softWrap = false,
        )
    }
}

@Composable
private fun CheckRow(label: String, checked: Boolean, onChange: (Boolean) -> Unit) {
    Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.clickable { onChange(!checked) }) {
        Checkbox(checked = checked, onCheckedChange = onChange)
        Spacer(Modifier.width(2.dp))
        Text(label, color = LocalPalette.current.text.toComposeColor(), fontSize = 14.sp)
    }
}

/**
 * One side of a custom page, in millimetres. The field keeps whatever is typed so a number can be
 * cleared and retyped; only a value that parses inside the settable range reaches the preference.
 */
@Composable
private fun MillimetreField(label: String, value: Double, onChange: (Double) -> Unit) {
    var text by remember { mutableStateOf(formatMm(value)) }
    // Adopt an outside change (Reset to defaults) without ever rewriting what is being typed.
    LaunchedEffect(value) { if (text.trim().toDoubleOrNull() != value) text = formatMm(value) }
    OutlinedTextField(
        value = text,
        onValueChange = { raw ->
            text = raw
            parseMm(raw)?.let(onChange)
        },
        singleLine = true,
        label = { Text(label, fontSize = 12.sp) },
        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal, imeAction = ImeAction.Done),
        modifier = Modifier.width(136.dp),
    )
}

@Composable
internal fun OptionDropdown(options: List<Pair<String, String>>, selectedId: String, checked: Set<String> = emptySet(), onSelect: (String) -> Unit) {
    var expanded by remember { mutableStateOf(false) }
    val palette = LocalPalette.current
    val label = options.firstOrNull { it.first == selectedId }?.second ?: options.first().second
    Box {
        Row(
            Modifier
                .clip(MaterialTheme.shapes.small)
                .border(1.dp, palette.border.toComposeColor(), MaterialTheme.shapes.small)
                .clickable { expanded = true }
                .padding(start = 12.dp, end = 8.dp, top = 6.dp, bottom = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(label, color = palette.text.toComposeColor(), fontSize = 14.sp)
            Spacer(Modifier.width(6.dp))
            Icon(XnotesIcons.chevronDown, null, tint = palette.textDim.toComposeColor(), modifier = Modifier.size(16.dp))
        }
        DropdownMenu(expanded = expanded, onDismissRequest = { expanded = false }) {
            options.forEach { (id, lbl) ->
                DropdownMenuItem(
                    text = { Text(lbl) },
                    trailingIcon = if (id in checked) {
                        { Icon(XnotesIcons.check, null, tint = palette.textDim.toComposeColor(), modifier = Modifier.size(14.dp)) }
                    } else null,
                    onClick = { onSelect(id); expanded = false },
                )
            }
        }
    }
}

// --- fork-specific Preferences pages, laid out with the app's shared preference cards ---

@Composable
internal fun ocrGroups(s: PrefsState): List<PrefGroup> {
    val p = s.prefs
    return listOf(
        PrefGroup(
            listOf(
                switchItem(
                    stringResource(R.string.pref_handwriting_search),
                    p.handwritingSearch,
                    stringResource(R.string.pref_handwriting_search_desc),
                ) { s.update(p.copy(handwritingSearch = it)) },
                PrefItem(stringResource(R.string.pref_ocr_handwriting_language), anchor = TutorialAnchor.PREFS_OCR_LANGUAGE) {
                    Column(Modifier.fillMaxWidth().padding(start = 16.dp, end = 14.dp, top = 12.dp, bottom = 12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        PrefLabel(stringResource(R.string.pref_ocr_handwriting_language))
                        HandwritingLanguageControls(p.ocrLanguage) { s.update(p.copy(ocrLanguage = it)) }
                    }
                },
                PrefItem(stringResource(R.string.pref_math_ocr_title), anchor = TutorialAnchor.PREFS_OCR_MATH) {
                    Column(Modifier.fillMaxWidth().padding(start = 16.dp, end = 14.dp, top = 12.dp, bottom = 12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        PrefLabel(stringResource(R.string.pref_math_ocr_title))
                        MathAddonControls(p, s::update)
                    }
                },
                PrefItem(stringResource(R.string.pref_speech_title)) {
                    Column(Modifier.fillMaxWidth().padding(start = 16.dp, end = 14.dp, top = 12.dp, bottom = 12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        PrefLabel(stringResource(R.string.pref_speech_title))
                        SpeechDictationControls(p, s::update)
                        SpeechModelControls()
                    }
                },
            ),
            caption = stringResource(R.string.pref_ocr),
        ),
        PrefGroup(
            listOf(
                PrefItem(stringResource(R.string.latex_ai_section), anchor = TutorialAnchor.PREFS_OCR_AI) {
                    Column(Modifier.fillMaxWidth().padding(start = 16.dp, end = 14.dp, top = 12.dp, bottom = 14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        PrefLabel(stringResource(R.string.latex_ai_section), stringResource(R.string.latex_ai_help))
                        LlmSettingsControls(p, s::update)
                    }
                },
            ),
            caption = stringResource(R.string.latex_ai_section),
        ),
        PrefGroup(
            buildList {
                fun intOptions(base: List<Int>, current: Int, suffix: String = ""): List<Pair<Int, String>> =
                    (base + current).distinct().sorted().map { it to "$it$suffix" }
                add(switchItem(stringResource(R.string.pref_llm_use_rag), p.llmUseRag, stringResource(R.string.pref_llm_use_rag_desc), anchor = TutorialAnchor.PREFS_OCR_LLM) {
                    s.update(p.copy(llmUseRag = it))
                })
                add(choiceItem(
                    stringResource(R.string.pref_llm_rag_chunk_size),
                    intOptions(listOf(200, 400, 800, 1200, 1600, 2400, 4000), p.llmRagChunkSize),
                    p.llmRagChunkSize,
                    desc = stringResource(R.string.pref_llm_rag_chunk_size_desc),
                ) { s.update(p.copy(llmRagChunkSize = it)) })
                add(choiceItem(
                    stringResource(R.string.pref_llm_rag_top_k),
                    intOptions(listOf(1, 2, 3, 4, 5, 6, 8, 10), p.llmRagTopK),
                    p.llmRagTopK,
                    desc = stringResource(R.string.pref_llm_rag_top_k_desc),
                ) { s.update(p.copy(llmRagTopK = it)) })
                add(switchItem(stringResource(R.string.pref_llm_embed_on_save), p.llmEmbedOnSave, stringResource(R.string.pref_llm_embed_on_save_desc)) {
                    s.update(p.copy(llmEmbedOnSave = it))
                })
                add(switchItem(stringResource(R.string.pref_llm_lazy_tools), p.llmLazyNoteTools, stringResource(R.string.pref_llm_lazy_tools_desc)) {
                    s.update(p.copy(llmLazyNoteTools = it))
                })
                add(choiceItem(
                    stringResource(R.string.pref_llm_chat_window),
                    intOptions(listOf(2, 4, 6, 8, 12, 20), p.llmChatWindow),
                    p.llmChatWindow,
                    desc = stringResource(R.string.pref_llm_chat_window_desc),
                ) { s.update(p.copy(llmChatWindow = it)) })
                add(switchItem(stringResource(R.string.pref_llm_rolling_summary), p.llmRollingSummary, stringResource(R.string.pref_llm_rolling_summary_desc)) {
                    s.update(p.copy(llmRollingSummary = it))
                })
                add(switchItem(stringResource(R.string.pref_llm_send_selection), p.llmSendActiveSelection, stringResource(R.string.pref_llm_send_selection_desc)) {
                    s.update(p.copy(llmSendActiveSelection = it))
                })
                add(switchItem(stringResource(R.string.pref_llm_extract_images), p.llmExtractImagesOnce, stringResource(R.string.pref_llm_extract_images_desc)) {
                    s.update(p.copy(llmExtractImagesOnce = it))
                })
                add(switchItem(stringResource(R.string.pref_llm_strip_history_images), p.llmStripHistoryImages, stringResource(R.string.pref_llm_strip_history_images_desc)) {
                    s.update(p.copy(llmStripHistoryImages = it))
                })
                add(choiceItem(
                    stringResource(R.string.pref_llm_image_max_dim),
                    intOptions(listOf(512, 768, 1024, 1280, 1600, 2048), p.llmImageMaxDimPx, " px"),
                    p.llmImageMaxDimPx,
                    desc = stringResource(R.string.pref_llm_image_max_dim_desc),
                ) { s.update(p.copy(llmImageMaxDimPx = it)) })
                add(switchItem(stringResource(R.string.pref_llm_image_low_detail), p.llmImageLowDetail, stringResource(R.string.pref_llm_image_low_detail_desc)) {
                    s.update(p.copy(llmImageLowDetail = it))
                })
                add(switchItem(stringResource(R.string.pref_llm_prompt_caching), p.llmPromptCaching, stringResource(R.string.pref_llm_prompt_caching_desc)) {
                    s.update(p.copy(llmPromptCaching = it))
                })
                add(choiceItem(
                    stringResource(R.string.pref_llm_background_model),
                    listOf(
                        "light" to stringResource(R.string.llm_light_default),
                        "reasoning" to stringResource(R.string.llm_reasoning_default),
                    ),
                    p.llmBackgroundModelRole,
                    desc = stringResource(R.string.pref_llm_background_model_desc),
                ) { s.update(p.copy(llmBackgroundModelRole = it)) })
                add(switchItem(stringResource(R.string.pref_llm_trim_formatting), p.llmTrimFormatting, stringResource(R.string.pref_llm_trim_formatting_desc)) {
                    s.update(p.copy(llmTrimFormatting = it))
                })
                add(choiceItem(
                    stringResource(R.string.pref_llm_max_output_tokens),
                    intOptions(listOf(512, 1024, 2048, 4096, 8192), p.llmMaxOutputTokens),
                    p.llmMaxOutputTokens,
                    desc = stringResource(R.string.pref_llm_max_output_tokens_desc),
                ) { s.update(p.copy(llmMaxOutputTokens = it)) })
                add(choiceItem(
                    stringResource(R.string.pref_llm_chat_width),
                    (listOf(0.30f, 0.40f, 0.50f, 0.60f, 0.75f, 0.90f, 1.0f) + p.llmChatWidthFraction)
                        .distinct().sorted().map { v -> v to "${Math.round(v * 100)}%" },
                    p.llmChatWidthFraction,
                    desc = stringResource(R.string.pref_llm_chat_width_desc),
                ) { s.update(p.copy(llmChatWidthFraction = it)) })
                add(choiceItem(
                    stringResource(R.string.pref_llm_chat_height),
                    (listOf(0.40f, 0.55f, 0.70f, 0.85f, 1.0f) + p.llmChatHeightFraction)
                        .distinct().sorted().map { v -> v to "${Math.round(v * 100)}%" },
                    p.llmChatHeightFraction,
                    desc = stringResource(R.string.pref_llm_chat_height_desc),
                ) { s.update(p.copy(llmChatHeightFraction = it)) })
            },
            caption = stringResource(R.string.pref_llm_optimizations),
            info = stringResource(R.string.pref_llm_optimizations_info),
        ),
    )
}

@Composable
internal fun browserGroups(s: PrefsState): List<PrefGroup> {
    val p = s.prefs
    val engines = listOf(
        "ddg" to stringResource(R.string.browser_engine_ddg),
        "google" to stringResource(R.string.browser_engine_google),
        "bing" to stringResource(R.string.browser_engine_bing),
        "brave" to stringResource(R.string.browser_engine_brave),
    )
    return listOf(
        PrefGroup(
            listOf(
                PrefItem(stringResource(R.string.pref_browser_homepage), stringResource(R.string.pref_browser_homepage_desc)) {
                    Column(
                        Modifier.fillMaxWidth().padding(start = 16.dp, end = 14.dp, top = 12.dp, bottom = 14.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        PrefLabel(stringResource(R.string.pref_browser_homepage), stringResource(R.string.pref_browser_homepage_desc))
                        PrefTextInput(
                            p.browserHomepage,
                            { s.update(p.copy(browserHomepage = it.take(2048))) },
                            Modifier.fillMaxWidth(),
                            placeholder = Preferences.BROWSER_DEFAULT_HOMEPAGE,
                        )
                    }
                },
                choiceItem(stringResource(R.string.pref_browser_search_engine), engines, p.browserSearchEngine) {
                    s.update(p.copy(browserSearchEngine = it))
                },
            ),
            caption = stringResource(R.string.pref_browser_start),
        ),
        PrefGroup(
            listOf(
                switchItem(
                    stringResource(R.string.pref_browser_offline_only),
                    p.browserOfflineOnly,
                    stringResource(R.string.pref_browser_offline_only_desc),
                ) { s.update(p.copy(browserOfflineOnly = it)) },
                switchItem(
                    stringResource(R.string.pref_browser_https_only),
                    p.browserHttpsOnly,
                    stringResource(R.string.pref_browser_https_only_desc),
                ) { s.update(p.copy(browserHttpsOnly = it)) },
                switchItem(
                    stringResource(R.string.pref_browser_javascript),
                    p.browserJavaScript,
                    stringResource(R.string.pref_browser_javascript_desc),
                ) { s.update(p.copy(browserJavaScript = it)) },
                switchItem(
                    stringResource(R.string.pref_browser_third_party_cookies),
                    p.browserThirdPartyCookies,
                    stringResource(R.string.pref_browser_third_party_cookies_desc),
                ) { s.update(p.copy(browserThirdPartyCookies = it)) },
                switchItem(
                    stringResource(R.string.pref_browser_private_mode),
                    p.browserPrivateMode,
                    stringResource(R.string.pref_browser_private_mode_desc),
                ) { s.update(p.copy(browserPrivateMode = it)) },
                switchItem(
                    stringResource(R.string.pref_browser_safe_browsing),
                    p.browserSafeBrowsing,
                    stringResource(R.string.pref_browser_safe_browsing_desc),
                ) { s.update(p.copy(browserSafeBrowsing = it)) },
            ),
            caption = stringResource(R.string.pref_browser_security),
            info = stringResource(R.string.pref_browser_security_info),
        ),
    )
}

@Composable
internal fun securityGroups(s: PrefsState): List<PrefGroup> {
    val e = s.editor
    return listOf(
        PrefGroup(
            listOf(
                PrefItem(stringResource(R.string.pref_encryption), anchor = TutorialAnchor.PREFS_SECURITY_OPENPGP) {
                    Column(Modifier.fillMaxWidth().padding(start = 16.dp, end = 14.dp, top = 12.dp, bottom = 12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        PrefLabel(stringResource(R.string.pref_encryption))
                        EncryptionSettings(e)
                    }
                },
            ),
            caption = stringResource(R.string.pref_encryption),
        ),
    )
}

@Composable
internal fun stylusCalibrationItem(s: PrefsState): PrefItem {
    val p = s.prefs
    return PrefItem(stringResource(R.string.pref_stylus_calibrate)) {
        Column(Modifier.fillMaxWidth().padding(start = 16.dp, end = 14.dp, top = 12.dp, bottom = 12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            StylusCalibrationSettings(p, s::update)
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun HiddenShapesControl(p: Preferences, update: (Preferences) -> Unit) {
    val hidden = p.hiddenShapes
    fun toggle(key: String) {
        update(p.copy(hiddenShapes = if (key in hidden) hidden - key else hidden + key))
    }
    Column(Modifier.fillMaxWidth().padding(start = 16.dp, end = 14.dp, top = 12.dp, bottom = 14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text(stringResource(R.string.pref_hidden_shapes_help), color = LocalPalette.current.textDim.toComposeColor(), fontSize = 12.sp)
        for (page in ShapePresets.pages) {
            val pageShown = page.key !in hidden
            Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.clickable { toggle(page.key) }) {
                RowCheck(pageShown)
                Spacer(Modifier.width(10.dp))
                Text(stringResource(pageLabel(page)), color = LocalPalette.current.text.toComposeColor(), fontSize = 14.sp)
            }
            if (pageShown) {
                FlowRow(horizontalArrangement = Arrangement.spacedBy(5.dp), verticalArrangement = Arrangement.spacedBy(5.dp)) {
                    for (preset in page.presets) {
                        KindChip(ShapeIcons.of(preset), chipLabel(preset), selected = preset.key !in hidden, latex = chipLatex(preset)) { toggle(preset.key) }
                    }
                }
            }
        }
        for (page in ConnectorPresets.pages) {
            val pageShown = page.key !in hidden
            Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.clickable { toggle(page.key) }) {
                RowCheck(pageShown)
                Spacer(Modifier.width(10.dp))
                Text(stringResource(connectorPageLabel(page)), color = LocalPalette.current.text.toComposeColor(), fontSize = 14.sp)
            }
            if (pageShown) {
                FlowRow(horizontalArrangement = Arrangement.spacedBy(5.dp), verticalArrangement = Arrangement.spacedBy(5.dp)) {
                    for (preset in page.presets) {
                        KindChip(ShapeIcons.connector(preset), stringResource(connectorLabel(preset.key)), selected = preset.key !in hidden) { toggle(preset.key) }
                    }
                }
            }
        }
    }
}

/** A scaled live preview of the current Polars Notes or Polars Canvas toolbar from General preferences. */
@Composable
internal fun ToolbarPreferencesPreview(s: PrefsState) {
    val p = s.prefs
    val e = s.editor
    val palette = LocalPalette.current
    var canvas by remember { mutableStateOf(false) }
    val context = if (canvas) com.xnotes.core.tools.ToolbarContext.CANVAS else com.xnotes.core.tools.ToolbarContext.NOTE
    val workspace = e.toolbarWorkspaces.forContext(context)
    val noteWidth = e.newNotePageMm(p.defaultPageOrientation).first
    val noteSurface = remember(e.newNoteStyle, p, palette, noteWidth) {
        toolbarPreviewNoteSurface(e.newNoteStyle, p, palette, noteWidth)
    }
    val canvasSurface = remember(e.newCanvasBackground, p, palette) {
        toolbarPreviewCanvasSurface(e.newCanvasBackground, p, palette)
    }
    val surface = if (canvas) canvasSurface else noteSurface
    val selectedId = workspace.bars.firstOrNull()?.id.orEmpty()
    Column(
        Modifier.fillMaxWidth().padding(start = 16.dp, end = 14.dp, top = 10.dp, bottom = 14.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End, verticalAlignment = Alignment.CenterVertically) {
            PanelChip("Polars Notes", icon = XnotesIcons.file, selected = !canvas) {
                canvas = false
            }
            Spacer(Modifier.width(6.dp))
            PanelChip("Polars Canvas", icon = XnotesIcons.canvas, selected = canvas) {
                canvas = true
            }
        }
        if (canvas && e.toolbarWorkspaces.shared) {
            Text(
                "Polars Canvas is using the Polars Notes toolbar.",
                color = LocalPalette.current.textDim.toComposeColor(), fontSize = 12.sp,
            )
        }
        ToolbarWorkspacePreview(
            workspace = workspace,
            look = p.toolbarLook,
            selectedId = selectedId,
            selectedEntry = null,
            colors = e.toolbarColors.take(e.toolbarColorCount),
            activeColorIndex = e.activeColorIndex,
            pageNumber = e.pageIndex + 1,
            pageCount = e.pageCount,
            zoomLabel = "${e.zoomPercent}%",
            titleLabel = e.title,
            onSelectBar = {},
            onSelectEntry = { _, _, _ -> },
            onMoveBar = { _, _ -> },
            surface = surface,
            heightLimit = 260.dp,
            readOnly = true,
        )
    }
}

@Composable
internal fun toolbarForkGroups(s: PrefsState): List<PrefGroup> {
    val p = s.prefs
    return listOf(
        PrefGroup(
            listOf(
                navItem(
                    stringResource(R.string.toolbar_configure),
                    stringResource(R.string.toolbar_workspace_intro),
                    icon = XnotesIcons.sliders,
                    anchor = TutorialAnchor.PREFS_TOOLBAR_CONFIGURE,
                ) { s.open(PrefCategory.TOOLBAR, PrefSub.WORKSPACES) },
                navItem(
                    stringResource(R.string.pref_selection_and_tab_bar),
                    stringResource(R.string.pref_selection_and_tab_bar_help),
                    icon = XnotesIcons.more,
                ) { s.open(PrefCategory.TOOLBAR, PrefSub.SELECTION_TAB_BARS) },
                PrefItem(stringResource(R.string.pref_split_toolbars)) {
                    Column(Modifier.fillMaxWidth().padding(start = 16.dp, end = 14.dp, top = 12.dp, bottom = 12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        PrefLabel(stringResource(R.string.pref_split_toolbars))
                        SplitToolbarPreferences(p, s::updateHome)
                    }
                },
            ),
            caption = stringResource(R.string.pref_toolbar),
        ),
        PrefGroup(
            listOf(
                PrefItem(stringResource(R.string.pref_hidden_shapes), stringResource(R.string.pref_hidden_shapes_help)) {
                    HiddenShapesControl(p) { s.updateHome(it) }
                },
            ),
            caption = stringResource(R.string.pref_hidden_shapes),
            info = stringResource(R.string.pref_hidden_shapes_help),
        ),
    )
}
