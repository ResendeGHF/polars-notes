package com.xnotes.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.LinearProgressIndicator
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
import com.xnotes.platform.SpeechModel
import com.xnotes.platform.SpeechModelManifest
import com.xnotes.ui.theme.LocalPalette
import com.xnotes.ui.theme.toComposeColor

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
