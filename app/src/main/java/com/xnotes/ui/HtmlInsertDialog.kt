package com.xnotes.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.xnotes.R
import com.xnotes.settings.Preferences
import com.xnotes.ui.theme.LocalPalette
import com.xnotes.ui.theme.toComposeColor

/** Options collected by the HTML insert modal for a page or a browser icon. */
internal data class HtmlInsertOptions(val allowNetwork: Boolean, val allowStorage: Boolean)

/**
 * Modal shown before picking an HTML file. It exposes the per-item internet permission (which
 * only works together with the global Browser preference) and, for browser icons, the optional
 * note-local history/cookies persistence toggle. Both default to off.
 */
@Composable
internal fun HtmlInsertDialog(
    shortcut: Boolean,
    prefs: Preferences,
    onDismiss: () -> Unit,
    onConfirm: (HtmlInsertOptions) -> Unit,
) {
    val palette = LocalPalette.current
    val globalOffline = prefs.browserOfflineOnly
    val globalPrivate = prefs.browserPrivateMode
    var allowNetwork by remember { mutableStateOf(false) }
    var allowStorage by remember { mutableStateOf(false) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = {
            Text(
                stringResource(if (shortcut) R.string.html_insert_shortcut_title else R.string.html_insert_page_title),
                color = palette.text.toComposeColor(),
                fontWeight = FontWeight.SemiBold,
            )
        },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp), modifier = Modifier.fillMaxWidth()) {
                    Switch(
                        checked = allowNetwork && !globalOffline,
                        enabled = !globalOffline,
                        onCheckedChange = { allowNetwork = it },
                    )
                    Column(Modifier.weight(1f)) {
                        Text(
                            stringResource(R.string.html_insert_allow_network),
                            color = palette.text.toComposeColor(),
                            fontWeight = FontWeight.Medium,
                            fontSize = 14.sp,
                        )
                        Text(
                            stringResource(if (globalOffline) R.string.html_insert_blocked_offline else R.string.html_insert_allow_network_hint),
                            color = palette.textDim.toComposeColor(),
                            fontSize = 11.5.sp,
                        )
                    }
                }
                if (shortcut) {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp), modifier = Modifier.fillMaxWidth()) {
                        Switch(
                            checked = allowStorage && !globalPrivate,
                            enabled = !globalPrivate,
                            onCheckedChange = { allowStorage = it },
                        )
                        Column(Modifier.weight(1f)) {
                            Text(
                                stringResource(R.string.html_insert_allow_storage),
                                color = palette.text.toComposeColor(),
                                fontWeight = FontWeight.Medium,
                                fontSize = 14.sp,
                            )
                            Text(
                                stringResource(if (globalPrivate) R.string.html_insert_blocked_private else R.string.html_insert_allow_storage_hint),
                                color = palette.textDim.toComposeColor(),
                                fontSize = 11.5.sp,
                            )
                        }
                    }
                } else {
                    Text(
                        stringResource(R.string.html_insert_allow_network_hint),
                        color = palette.textDim.toComposeColor(),
                        fontSize = 11.5.sp,
                    )
                }
            }
        },
        confirmButton = {
            TextButton(onClick = {
                onConfirm(
                    HtmlInsertOptions(
                        allowNetwork = allowNetwork && !globalOffline,
                        allowStorage = shortcut && allowStorage && !globalPrivate,
                    ),
                )
            }) { Text(stringResource(R.string.html_insert_choose_file)) }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text(stringResource(R.string.cancel)) }
        },
    )
}
