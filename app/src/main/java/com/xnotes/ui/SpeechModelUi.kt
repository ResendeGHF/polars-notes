package com.xnotes.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.xnotes.R
import com.xnotes.core.speech.SpeechLanguages
import com.xnotes.platform.SpeechModel
import com.xnotes.platform.SpeechModelManifest
import com.xnotes.settings.Preferences
import java.util.Locale
import com.xnotes.ui.theme.LocalPalette
import com.xnotes.ui.theme.toComposeColor

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun SpeechDictationControls(prefs: Preferences, update: (Preferences) -> Unit) {
    val palette = LocalPalette.current
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Row(
            Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(
                    stringResource(R.string.pref_speech_system_title),
                    color = palette.text.toComposeColor(),
                    fontSize = 13.sp,
                    fontWeight = androidx.compose.ui.text.font.FontWeight.Medium,
                )
                Text(
                    stringResource(R.string.pref_speech_system_help),
                    color = palette.textDim.toComposeColor(),
                    fontSize = 11.sp,
                    lineHeight = 15.sp,
                )
            }
            Switch(
                checked = prefs.speechUseSystem,
                onCheckedChange = { update(prefs.copy(speechUseSystem = it)) },
            )
        }
        Text(
            stringResource(R.string.pref_speech_language_title),
            color = palette.text.toComposeColor(),
            fontSize = 12.sp,
            fontWeight = androidx.compose.ui.text.font.FontWeight.Medium,
        )
        FlowRow(
            horizontalArrangement = Arrangement.spacedBy(6.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            PanelChip(
                stringResource(R.string.pref_speech_language_auto),
                selected = prefs.speechLanguage.isEmpty(),
            ) { update(prefs.copy(speechLanguage = "")) }
            for (tag in SpeechLanguages.UI_TAGS) {
                if (tag.isEmpty()) continue
                val locale = Locale.forLanguageTag(tag)
                val label = locale.getDisplayName(Locale.getDefault()).replaceFirstChar { ch ->
                    if (ch.isLowerCase()) ch.titlecase(Locale.getDefault()) else ch.toString()
                }
                PanelChip(label, selected = prefs.speechLanguage == tag) {
                    update(prefs.copy(speechLanguage = tag))
                }
            }
        }
        Text(
            stringResource(R.string.pref_speech_language_help),
            color = palette.textDim.toComposeColor(),
            fontSize = 11.sp,
            lineHeight = 15.sp,
        )
    }
}

/**
 * Download/remove controls for the optional local speech-to-text model, shared by Preferences and
 * the transcript pane. Nothing is downloaded until the user presses Download; after that the model
 * runs offline and can be deleted at any time.
 */
@Composable
internal fun SpeechModelControls(
    showDelete: Boolean = true,
    onInstalled: (() -> Unit)? = null,
) {
    val context = LocalContext.current
    val palette = LocalPalette.current
    LaunchedEffect(Unit) { SpeechModel.refresh(context) }
    val state by SpeechModel.state.collectAsState()
    var confirmDelete by remember { mutableStateOf(false) }
    val sizeMb = SpeechModelManifest.downloadBytes / 1_000_000
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text(
            stringResource(R.string.pref_speech_help),
            color = palette.textDim.toComposeColor(),
            fontSize = 12.sp,
        )
        when (val s = state) {
            SpeechModel.State.Installed -> {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Text(
                        stringResource(R.string.speech_model_ready),
                        color = palette.text.toComposeColor(),
                        fontSize = 13.sp,
                    )
                    if (showDelete) {
                        TextButton(onClick = { confirmDelete = true }) {
                            Text(stringResource(R.string.delete), fontSize = 13.sp)
                        }
                    }
                }
            }
            SpeechModel.State.Missing -> {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    TextButton(onClick = { SpeechModel.startDownload(context) }) {
                        Text(stringResource(R.string.pref_speech_download, sizeMb), fontSize = 13.sp)
                    }
                }
            }
            is SpeechModel.State.Downloading -> {
                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    LinearProgressIndicator(
                        progress = { if (s.total > 0) s.done.toFloat() / s.total else 0f },
                        modifier = Modifier.fillMaxWidth(),
                    )
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(
                            stringResource(R.string.pref_speech_progress, s.done / 1_000_000, s.total / 1_000_000),
                            color = palette.text.toComposeColor(),
                            fontSize = 12.sp,
                        )
                        TextButton(onClick = { SpeechModel.cancelDownload(context) }) {
                            Text(stringResource(R.string.cancel), fontSize = 13.sp)
                        }
                    }
                }
            }
            is SpeechModel.State.Failed -> {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(
                        stringResource(R.string.pref_speech_download_failed, s.message),
                        color = palette.danger.toComposeColor(),
                        fontSize = 12.sp,
                        modifier = Modifier.weight(1f),
                    )
                    TextButton(onClick = { SpeechModel.startDownload(context) }) {
                        Text(stringResource(R.string.pref_speech_retry), fontSize = 13.sp)
                    }
                }
            }
        }
        if (state == SpeechModel.State.Installed) {
            Text(
                stringResource(
                    R.string.speech_model_meta,
                    SpeechModelManifest.ID,
                    SpeechModelManifest.VERSION,
                    sizeMb,
                ),
                color = palette.textDim.toComposeColor(),
                fontSize = 11.sp,
            )
        }
    }
    LaunchedEffect(state) {
        if (state == SpeechModel.State.Installed) onInstalled?.invoke()
    }
    if (confirmDelete) {
        AlertDialog(
            onDismissRequest = { confirmDelete = false },
            title = { Text(stringResource(R.string.pref_speech_delete_title)) },
            text = { Text(stringResource(R.string.pref_speech_delete_body, sizeMb)) },
            confirmButton = {
                TextButton(onClick = {
                    SpeechModel.delete(context)
                    confirmDelete = false
                }) { Text(stringResource(R.string.delete)) }
            },
            dismissButton = {
                TextButton(onClick = { confirmDelete = false }) { Text(stringResource(R.string.cancel)) }
            },
        )
    }
}

/** Modal shown when dictation is attempted before the local model has been downloaded. */
@Composable
internal fun SpeechModelDownloadDialog(onDismiss: () -> Unit) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.speech_model_dialog_title)) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Text(
                    stringResource(R.string.speech_model_dialog_intro),
                    color = LocalPalette.current.text.toComposeColor(),
                    fontSize = 13.sp,
                )
                SpeechModelControls(showDelete = false)
            }
        },
        confirmButton = {
            TextButton(onClick = onDismiss) { Text(stringResource(R.string.close)) }
        },
        modifier = Modifier.padding(4.dp),
    )
}
