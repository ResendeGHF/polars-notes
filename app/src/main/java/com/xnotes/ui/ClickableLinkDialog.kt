package com.xnotes.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.xnotes.R
import com.xnotes.core.links.DocLink
import com.xnotes.core.links.LinkTarget
import com.xnotes.ui.theme.LocalPalette
import com.xnotes.ui.theme.toComposeColor

/**
 * Add or edit a clickable link: either a website (or mail address) opened by the
 * system, or a coordinate on a page of this document. This is deliberately separate
 * from [NoteLinkDialog]: note links create note buttons and graph edges, while this
 * dialog changes the text or element that was selected.
 */
@Composable
internal fun ClickableLinkDialog(
    initial: String?,
    canPickPoint: Boolean,
    onConfirm: (String) -> Unit,
    onRemove: (() -> Unit)?,
    onPickPoint: (() -> Unit)?,
    onDismiss: () -> Unit,
) {
    val initialTarget = remember(initial) { DocLink.parse(initial) }
    val initialUrl = (initialTarget as? LinkTarget.Url)?.url
    val point = initialTarget as? LinkTarget.Point
    val tabs = buildList {
        add(stringResource(R.string.link_tab_website))
        if (canPickPoint || point != null) add(stringResource(R.string.link_tab_location))
    }
    val locationTab = tabs.size - 1
    var tab by remember {
        mutableStateOf(if (initialTarget is LinkTarget.Point && tabs.size > 1) 1 else 0)
    }
    var website by remember { mutableStateOf(initialUrl.orEmpty()) }
    var error by remember { mutableStateOf<String?>(null) }
    val websiteError = stringResource(R.string.link_website_error)
    val trimmed = website.trim()
    val normalized = DocLink.normalizeWeb(trimmed)
    val canSave = if (tab == 0) {
        normalized != null || (trimmed.isEmpty() && initial != null)
    } else {
        point != null
    }

    fun submit() {
        error = null
        if (tab == 0) {
            if (trimmed.isEmpty()) {
                if (initial != null) {
                    if (onRemove != null) onRemove() else onConfirm("")
                }
                return
            }
            val url = normalized
            if (url == null) {
                error = websiteError
                return
            }
            onConfirm(url)
        } else {
            val p = point ?: return
            onConfirm(DocLink.point(p.page, p.x, p.y))
        }
    }

    SheetDialog(
        title = stringResource(R.string.clickable_link),
        text = stringResource(R.string.clickable_link_intro),
        onDismiss = onDismiss,
        width = 360.dp,
        gap = 10.dp,
        action = if (initial != null && onRemove != null) {
            {
                PanelChip(stringResource(R.string.link_remove), onClick = onRemove)
            }
        } else {
            null
        },
        foot = {
            DialogButtons {
                DialogButton(stringResource(R.string.cancel), onClick = onDismiss)
                DialogButton(stringResource(R.string.save), kind = ButtonKind.CONFIRM, enabled = canSave, onClick = ::submit)
            }
        },
    ) {
        Column(Modifier.padding(horizontal = 4.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            if (tabs.size > 1) {
                PanelSegmented(tabs, tab.coerceIn(0, tabs.lastIndex), { tab = it; error = null }, sunken = false)
            }
            if (tab == 0) {
                DialogField(
                    website,
                    { website = it; error = null },
                    label = stringResource(R.string.link_website_label),
                    placeholder = stringResource(R.string.link_website_placeholder),
                    error = error,
                    keyboardType = androidx.compose.ui.text.input.KeyboardType.Uri,
                    onDone = { if (canSave) submit() },
                    onEscape = onDismiss,
                )
            } else if (locationTab >= 0) {
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    LinkFieldLabel(
                        if (point != null) stringResource(R.string.link_location_selected, point.page + 1)
                        else stringResource(R.string.link_location_none),
                    )
                    PanelCard(padding = PaddingValues(0.dp)) {
                        DialogChoice(
                            title = stringResource(if (point != null) R.string.link_location_change else R.string.link_location_pick),
                            detail = stringResource(R.string.link_location_help),
                            onClick = { onPickPoint?.invoke() },
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun LinkFieldLabel(text: String) {
    Text(
        text,
        color = LocalPalette.current.textDim.toComposeColor(),
        fontSize = 12.sp,
        fontWeight = FontWeight.Medium,
        modifier = Modifier.padding(horizontal = 10.dp),
    )
}
