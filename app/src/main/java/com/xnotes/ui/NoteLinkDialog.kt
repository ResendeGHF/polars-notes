package com.xnotes.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.xnotes.R
import com.xnotes.core.model.NoteLinkItem
import com.xnotes.core.model.Rgba
import com.xnotes.ui.icons.XnotesIcons
import com.xnotes.ui.theme.LocalPalette
import com.xnotes.ui.theme.toComposeColor

/** A chosen self note-link spot: page-space on a paged note or content-space on a canvas. */
data class NoteLinkPoint(val page: Int, val x: Double, val y: Double, val canvas: Boolean = false)

/** The form half of creating a note link; the activity supplies the picked target file. */
data class NoteLinkForm(
    val displayName: String,
    val self: Boolean,
    val pages: List<Int>,
    val color: Rgba,
    val point: NoteLinkPoint? = null,
)

/**
 * The dialog's editable state, held by the caller (not the dialog) so opening the
 * in-app file picker — which swaps the dialog out — never resets the form.
 */
@Stable
class NoteLinkFormState {
    var displayName by mutableStateOf("")
    var self by mutableStateOf(true)
    var spec by mutableStateOf("")
    var color by mutableStateOf(NoteLinkItem.DEFAULT_COLOR)
    var point by mutableStateOf<NoteLinkPoint?>(null)

    fun reset() {
        displayName = ""
        self = true
        spec = ""
        color = NoteLinkItem.DEFAULT_COLOR
        point = null
    }

    /** Set a page spot from the paged coordinate picker; its page becomes the linked page. */
    fun setPoint(page: Int, x: Double, y: Double) {
        point = NoteLinkPoint(page, x, y, canvas = false)
        spec = (page + 1).toString()
    }

    /** Set a content-space spot from the infinite-canvas coordinate picker. */
    fun setCanvasPoint(x: Double, y: Double) {
        point = NoteLinkPoint(-1, x, y, canvas = true)
        spec = ""
    }

    /** The validated form, or null when required pages/location are missing. */
    fun toForm(canvas: Boolean = false): NoteLinkForm? {
        val parsed = NoteLinkItem.parsePages(spec)
        val spot = point?.takeIf { self }
        val pagedSpot = spot?.takeIf { !it.canvas }
        val canvasSpot = spot?.takeIf { it.canvas }
        val pages = if (pagedSpot != null && pagedSpot.page !in parsed) {
            (parsed + pagedSpot.page).distinct().sorted()
        } else parsed
        if (canvas) {
            if (self && canvasSpot == null) return null
            return NoteLinkForm(displayName.trim(), self, if (self) emptyList() else pages, color, if (self) canvasSpot else null)
        }
        if (pages.isEmpty()) return null
        return NoteLinkForm(displayName.trim(), self, pages, color, pagedSpot)
    }
}

/**
 * Dialog for creating a note link: a label, a target (this note, an app note or a
 * file), 1-based pages, an optional picked page spot when targeting this note, and the
 * shared colour picker. The button shape follows the app's corner preference.
 * [targetName] is the picked file's display name ("" = none yet).
 *
 * A note link is the button-and-graph link family. Clickable text/element links
 * (websites or a location in this note) use [ClickableLinkDialog] instead.
 */
@Composable
fun NoteLinkDialog(
    form: NoteLinkFormState,
    initialTargetName: String = "",
    targetName: String = "",
    recents: List<Rgba> = emptyList(),
    onPickFile: () -> Unit,
    onPickInternal: () -> Unit = {},
    onPickPoint: (() -> Unit)? = null,
    onConfirm: (NoteLinkForm) -> Unit,
    onDismiss: () -> Unit,
    canvas: Boolean = false,
) {
    val palette = LocalPalette.current
    var colorPickerOpen by remember { mutableStateOf(false) }
    var targetError by remember { mutableStateOf<String?>(null) }
    var pagesError by remember { mutableStateOf<String?>(null) }
    val badPages = stringResource(R.string.note_link_bad_pages)
    val badLocation = stringResource(R.string.note_link_bad_location)
    val needsTarget = stringResource(R.string.note_link_needs_target)
    val shown = if (form.self) initialTargetName else targetName

    fun submit() {
        targetError = null
        pagesError = null
        if (!form.self && targetName.isEmpty()) {
            targetError = needsTarget
            return
        }
        val f = form.toForm(canvas)
        if (f == null) {
            pagesError = if (canvas && form.self) badLocation else badPages
            return
        }
        onConfirm(f)
    }

    SheetDialog(
        title = stringResource(R.string.note_link),
        text = stringResource(R.string.note_link_intro),
        onDismiss = onDismiss,
        width = 360.dp,
        gap = 10.dp,
        foot = {
            DialogButtons {
                DialogButton(stringResource(R.string.cancel), onClick = onDismiss)
                DialogButton(stringResource(R.string.save), kind = ButtonKind.CONFIRM, onClick = ::submit)
            }
        },
    ) {
        Column(Modifier.padding(horizontal = 4.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            DialogField(
                form.displayName,
                { form.displayName = it },
                label = stringResource(R.string.note_link_display_name),
                onEscape = onDismiss,
            )
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                FieldLabel(stringResource(R.string.note_link_target))
                PanelSegmented(
                    listOf(stringResource(R.string.note_link_this_note), stringResource(R.string.note_link_another_note)),
                    if (form.self) 0 else 1,
                    { targetError = null; form.self = it == 0 },
                    sunken = false,
                )
                targetError?.let { ErrorText(it) }
            }
            if (!form.self) {
                PanelCard(padding = PaddingValues(0.dp)) {
                    DialogChoice(
                        title = if (shown.isEmpty()) stringResource(R.string.note_link_browse_notes) else shown,
                        detail = stringResource(R.string.note_link_browse_notes_help),
                        onClick = { targetError = null; onPickInternal() },
                    )
                    CardDivider(16.dp)
                    DialogChoice(
                        title = stringResource(R.string.note_link_choose_file),
                        detail = stringResource(R.string.note_link_choose_file_help),
                        onClick = { targetError = null; onPickFile() },
                    )
                }
            }
            if (!canvas || !form.self) {
                DialogField(
                    form.spec,
                    {
                        form.spec = it
                        pagesError = null
                        val p = form.point
                        if (p != null && !p.canvas && p.page !in NoteLinkItem.parsePages(it)) form.point = null
                    },
                    label = stringResource(R.string.note_link_pages),
                    placeholder = stringResource(
                        if (canvas) R.string.note_link_pages_optional_hint else R.string.note_link_pages_hint,
                    ),
                    error = pagesError,
                    onEscape = onDismiss,
                )
            } else if (pagesError != null) {
                ErrorText(pagesError!!)
            }
            if (form.self && onPickPoint != null) {
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    FieldLabel(stringResource(if (canvas) R.string.note_link_location_canvas else R.string.note_link_location))
                    PanelCard(padding = PaddingValues(0.dp)) {
                        val point = form.point
                        DialogChoice(
                            title = stringResource(
                                when {
                                    point != null -> R.string.link_location_change
                                    canvas -> R.string.link_location_pick_canvas
                                    else -> R.string.link_location_pick
                                },
                            ),
                            detail = if (point != null) {
                                if (point.canvas) stringResource(R.string.note_link_location_selected_canvas)
                                else stringResource(R.string.note_link_location_selected_detail, point.page + 1)
                            } else {
                                stringResource(if (canvas) R.string.link_location_help_canvas else R.string.link_location_help)
                            },
                            onClick = onPickPoint,
                        )
                    }
                    if (form.point != null && !(canvas && form.self)) {
                        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
                            PanelChip(stringResource(R.string.note_link_location_clear), onClick = { form.point = null })
                        }
                    }
                }
            }
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                FieldLabel(stringResource(R.string.note_link_color))
                Box {
                    val shape = MaterialTheme.shapes.medium
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(shape)
                            .background(panelColors().card)
                            .border(1.dp, palette.border.toComposeColor(), shape)
                            .clickable(role = Role.Button) { colorPickerOpen = true }
                            .padding(horizontal = 14.dp, vertical = 12.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        Box(
                            modifier = Modifier
                                .size(22.dp)
                                .clip(CircleShape)
                                .background(form.color.toComposeColor())
                                .border(1.dp, palette.border.toComposeColor(), CircleShape),
                        )
                        Text(
                            Rgba.toHex(form.color).uppercase(),
                            color = palette.text.toComposeColor(),
                            fontSize = 14.sp,
                            modifier = Modifier.weight(1f),
                        )
                        Icon(
                            XnotesIcons.next,
                            contentDescription = null,
                            tint = palette.textDim.toComposeColor(),
                            modifier = Modifier.size(16.dp),
                        )
                    }
                    if (colorPickerOpen) {
                        ColorPickerPopup(
                            initial = form.color,
                            recents = recents,
                            onDismiss = { colorPickerOpen = false },
                            onPick = { form.color = it },
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun FieldLabel(text: String) {
    Text(
        text,
        color = LocalPalette.current.textDim.toComposeColor(),
        fontSize = 12.sp,
        fontWeight = FontWeight.Medium,
        modifier = Modifier.padding(horizontal = 10.dp),
    )
}

@Composable
private fun ErrorText(text: String) {
    Text(
        text,
        color = LocalPalette.current.danger.toComposeColor(),
        fontSize = 12.sp,
        modifier = Modifier.padding(horizontal = 10.dp),
    )
}
