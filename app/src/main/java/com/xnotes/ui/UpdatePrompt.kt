package com.xnotes.ui

import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import com.xnotes.R
import com.xnotes.platform.UpdateManager

/** The prompt shown once a newer release has been downloaded: install now, or remind later. */
@Composable
internal fun UpdatePrompt() {
    val prompt by UpdateManager.prompt.collectAsState()
    val release = prompt ?: return
    val context = LocalContext.current
    val message = stringResource(R.string.update_available_message, release.displayVersion)
    val notes = release.notes.trim().take(800)
    SheetDialog(
        title = stringResource(R.string.update_available_title),
        text = if (notes.isEmpty()) message else "$message\n\n$notes",
        onDismiss = { UpdateManager.dismissPrompt() },
        foot = {
            DialogButtons {
                DialogButton(stringResource(R.string.update_later)) { UpdateManager.dismissPrompt() }
                DialogButton(
                    stringResource(R.string.update_install),
                    kind = ButtonKind.CONFIRM,
                ) {
                    UpdateManager.install(context)
                    UpdateManager.dismissPrompt()
                }
            }
        },
    )
}
