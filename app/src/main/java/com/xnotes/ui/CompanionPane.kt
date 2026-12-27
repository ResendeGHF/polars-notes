package com.xnotes.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.xnotes.R
import com.xnotes.share.ShareProtocol
import com.xnotes.share.companion.CompanionService
import com.xnotes.share.db.DeviceEntity
import com.xnotes.share.db.ShareStore
import com.xnotes.ui.icons.XnotesIcons
import com.xnotes.ui.theme.LocalPalette
import com.xnotes.ui.theme.toComposeColor
import java.text.DateFormat
import java.util.Date

/**
 * Companion pane: the desktop Linux companion this phone knows, which one is
 * active, and pairing new ones. At most one companion is connected; the rest
 * stay remembered but disconnected until picked.
 */
@Composable
fun CompanionPane(editor: Editor) {
    val palette = LocalPalette.current
    val context = LocalContext.current
    val status by CompanionService.companionStatus.collectAsState()
    val companionOn by CompanionService.companionOn.collectAsState()
    val codeNeeded by CompanionService.codeNeeded.collectAsState()
    val store = remember { ShareStore.of(context.applicationContext) }
    LaunchedEffect(Unit) { CompanionService.syncFlagFlows(context) }
    val allDevices by store.devices.collectAsState(initial = emptyList())
    val devices = remember(allDevices) { allDevices.filter { it.kind == com.xnotes.share.db.DeviceKind.LINUX } }
    val activeDevice by store.activeDevice.collectAsState(initial = null)

    var host by remember {
        mutableStateOf(
            context.getSharedPreferences(CompanionService.PREFS, 0).getString(CompanionService.KEY_IP, "") ?: "",
        )
    }
    var portText by remember {
        mutableStateOf(
            context.getSharedPreferences(CompanionService.PREFS, 0).getString(CompanionService.KEY_PORT, ShareProtocol.DEFAULT_PORT.toString())
                ?: ShareProtocol.DEFAULT_PORT.toString(),
        )
    }
    var code by remember { mutableStateOf("") }
    var ownName by remember {
        mutableStateOf(
            context.getSharedPreferences(CompanionService.PREFS, 0).getString(CompanionService.KEY_NAME, "") ?: "",
        )
    }
    var renameTarget by remember { mutableStateOf<DeviceEntity?>(null) }
    var renameText by remember { mutableStateOf("") }
    var forgetTarget by remember { mutableStateOf<DeviceEntity?>(null) }
    var editTarget by remember { mutableStateOf<DeviceEntity?>(null) }
    var editHost by remember { mutableStateOf("") }
    var editPort by remember { mutableStateOf("") }
    var showPolicy by remember { mutableStateOf(false) }

    if (showPolicy) {
        PolicyPane(editor, onBack = { showPolicy = false })
        return
    }

    fun saveTarget(): Pair<String, Int>? {
        val port = portText.toIntOrNull()?.takeIf { it in 1..65535 } ?: return null
        val target = host.trim().ifEmpty { "127.0.0.1" }
        context.getSharedPreferences(CompanionService.PREFS, 0).edit()
            .putString(CompanionService.KEY_IP, target)
            .putString(CompanionService.KEY_PORT, port.toString())
            .apply()
        return target to port
    }

    SponkaSheetPane(Modifier.fillMaxSize(), maxWidth = null, framed = false) {
        SponkaPaneHeader(
            title = stringResource(R.string.companion_title),
            subtitle = "Dial a Linux companion over TLS, then type the 6-digit code it shows. " +
                "For USB, run `adb reverse tcp:42317 tcp:42317` and use 127.0.0.1.",
            icon = XnotesIcons.link,
            trailing = {
                CompactSwitch(companionOn) { on ->
                    if (on) {
                        saveTarget()
                        CompanionService.setCompanionEnabled(context, true)
                    } else {
                        CompanionService.setCompanionEnabled(context, false)
                    }
                }
            },
        )
        Spacer(Modifier.height(10.dp))
        Column(
            Modifier.fillMaxWidth().weight(1f).verticalScroll(rememberScrollState()),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            SponkaSectionCard("This device", XnotesIcons.note) {
                DialogField(
                    value = ownName,
                    onValueChange = {
                        ownName = it
                        CompanionService.setOwnName(context, it.trim())
                    },
                    label = "This phone's nickname",
                    placeholder = android.os.Build.MODEL ?: "Android",
                    lines = 1,
                    enabled = companionOn,
                    modifier = Modifier.fillMaxWidth(),
                )
            }

            SponkaSectionCard("Pair a new companion", XnotesIcons.plus) {
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    DialogField(
                        value = host,
                        onValueChange = { host = it },
                        label = "Companion IP",
                        placeholder = "127.0.0.1",
                        enabled = companionOn,
                        modifier = Modifier.weight(1.6f),
                    )
                    DialogField(
                        value = portText,
                        onValueChange = { portText = it.filter { c -> c.isDigit() }.take(5) },
                        label = "Port",
                        enabled = companionOn,
                        keyboardType = KeyboardType.Number,
                        modifier = Modifier.weight(1f),
                    )
                }
                SponkaButton(
                    label = if (devices.isEmpty()) "Pair" else "Add",
                    kind = ButtonKind.CONFIRM,
                    enabled = companionOn,
                    icon = XnotesIcons.link,
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    val pair = saveTarget() ?: return@SponkaButton
                    CompanionService.reconnect(context, pair.first, pair.second)
                }
            }

            SponkaSectionCard("Connection", XnotesIcons.sync) {
                Row(
                    Modifier.fillMaxWidth().clip(MaterialTheme.shapes.small)
                        .background(panelColors().well).padding(horizontal = 12.dp, vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(9.dp),
                ) {
                    SponkaDot(status.connected)
                    Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                        Text(
                            when {
                                !companionOn -> "Companion off"
                                status.connected -> "Connected"
                                else -> "Not connected"
                            },
                            color = palette.text.toComposeColor(),
                            fontSize = 14.sp,
                            fontWeight = FontWeight.Medium,
                        )
                        Text(
                            status.paired?.let { "Paired device: $it" } ?: status.text.ifEmpty { "Not connected" },
                            color = palette.textDim.toComposeColor(),
                            fontSize = 12.sp,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    SponkaButton(
                        label = "Connect",
                        kind = ButtonKind.CHOICE,
                        enabled = companionOn && activeDevice != null,
                        icon = XnotesIcons.sync,
                        modifier = Modifier.weight(1f),
                    ) { activeDevice?.let { CompanionService.switchDevice(context, it.fp) } }
                    SponkaButton(
                        label = "Disconnect",
                        enabled = companionOn,
                        modifier = Modifier.weight(1f),
                    ) { CompanionService.disconnect() }
                }
                if (codeNeeded && companionOn) {
                    SponkaSectionLabel("Verification", XnotesIcons.lock)
                    Text(
                        "Enter the code shown on the desktop.",
                        color = palette.textDim.toComposeColor(),
                        fontSize = 13.sp,
                    )
                    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.Bottom, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        DialogField(
                            value = code,
                            onValueChange = { code = it.filter { c -> c.isDigit() }.take(6) },
                            label = "6-digit code",
                            keyboardType = KeyboardType.NumberPassword,
                            onDone = {
                                if (code.length == 6) {
                                    CompanionService.submitCode(context, code)
                                    code = ""
                                }
                            },
                            modifier = Modifier.weight(1f),
                        )
                        SponkaButton(
                            label = "Send",
                            kind = ButtonKind.CONFIRM,
                            enabled = code.length == 6,
                            modifier = Modifier.width(96.dp).height(48.dp),
                        ) {
                            CompanionService.submitCode(context, code)
                            code = ""
                        }
                    }
                }
            }

            PanelCard(padding = PaddingValues(0.dp)) {
                val shape = MaterialTheme.shapes.medium
                Row(
                    Modifier.fillMaxWidth().clip(shape).clickable(role = Role.Button) { showPolicy = true }
                        .padding(start = 14.dp, top = 14.dp, end = 12.dp, bottom = 14.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    Box(
                        Modifier.size(34.dp).clip(MaterialTheme.shapes.small).background(panelColors().well),
                        contentAlignment = Alignment.Center,
                    ) {
                        Icon(XnotesIcons.lock, null, tint = palette.accent.toComposeColor(), modifier = Modifier.size(17.dp))
                    }
                    Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                        Text("Shared files", color = palette.text.toComposeColor(), fontSize = 14.sp, fontWeight = FontWeight.Medium)
                        Text("Choose what the companion may see", color = palette.textDim.toComposeColor(), fontSize = 12.sp)
                    }
                    Icon(XnotesIcons.next, null, tint = palette.textDim.toComposeColor(), modifier = Modifier.size(16.dp))
                }
            }

            PanelCaption("Paired companions (${devices.size})")
            if (devices.isEmpty()) {
                PanelCard {
                    Text(
                        "None yet — pair a new companion above, then type the code it shows.",
                        color = palette.textDim.toComposeColor(),
                        fontSize = 13.sp,
                        lineHeight = 18.sp,
                    )
                }
            } else {
                devices.forEach { d ->
                    DeviceRow(
                        device = d,
                        companionOn = companionOn,
                        onSelect = { if (!d.active) CompanionService.switchDevice(context, d.fp) },
                        onRename = { renameTarget = d; renameText = d.nickname ?: "" },
                        onEdit = {
                            editTarget = d
                            editHost = d.host
                            editPort = if (d.port > 0) d.port.toString() else ""
                        },
                        onForget = { forgetTarget = d },
                    )
                }
            }
            Spacer(Modifier.height(2.dp))
        }
    }

    renameTarget?.let { d ->
        SheetDialog(
            title = "Rename companion",
            text = "Nickname (blank clears it).",
            onDismiss = { renameTarget = null },
            width = 360.dp,
            foot = {
                DialogButtons {
                    DialogButton("Cancel", onClick = { renameTarget = null })
                    DialogButton("Save", kind = ButtonKind.CONFIRM, onClick = {
                        CompanionService.renameDevice(context, d.fp, renameText.trim())
                        renameTarget = null
                    })
                }
            },
        ) {
            DialogField(
                value = renameText,
                onValueChange = { renameText = it },
                placeholder = d.name,
                autoFocus = true,
                onDone = {
                    CompanionService.renameDevice(context, d.fp, renameText.trim())
                    renameTarget = null
                },
                onEscape = { renameTarget = null },
            )
        }
    }
    forgetTarget?.let { d ->
        SheetDialog(
            title = "Forget ${d.displayName}?",
            text = "Its TLS pin and every share grant are deleted. You can pair it again any time.",
            onDismiss = { forgetTarget = null },
            width = 360.dp,
            foot = {
                ConfirmButtons(
                    confirm = "Forget",
                    onCancel = { forgetTarget = null },
                    kind = ButtonKind.DESTROY,
                ) {
                    CompanionService.forgetDevice(context, d.fp)
                    forgetTarget = null
                }
            },
        )
    }
    editTarget?.let { d ->
        SheetDialog(
            title = "Edit ${d.displayName}",
            onDismiss = { editTarget = null },
            width = 360.dp,
            foot = {
                DialogButtons {
                    DialogButton("Cancel", onClick = { editTarget = null })
                    DialogButton("Save", kind = ButtonKind.CONFIRM, onClick = {
                        val port = editPort.toIntOrNull()?.takeIf { it in 1..65535 } ?: 42317
                        CompanionService.editDevice(context, d.fp, editHost.ifEmpty { "127.0.0.1" }, port)
                        editTarget = null
                    })
                }
            },
        ) {
            DialogField(
                value = editHost,
                onValueChange = { editHost = it.trim() },
                label = "Companion IP",
                placeholder = "127.0.0.1",
            )
            DialogField(
                value = editPort,
                onValueChange = { editPort = it.filter { c -> c.isDigit() }.take(5) },
                label = "Port",
                keyboardType = KeyboardType.Number,
                onEscape = { editTarget = null },
            )
        }
    }
}

@Composable
private fun DeviceRow(
    device: DeviceEntity,
    companionOn: Boolean,
    onSelect: () -> Unit,
    onRename: () -> Unit,
    onEdit: () -> Unit,
    onForget: () -> Unit,
) {
    val palette = LocalPalette.current
    PanelCard(padding = PaddingValues(10.dp)) {
        Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Row(
                Modifier.fillMaxWidth().clip(MaterialTheme.shapes.small)
                    .clickable(enabled = companionOn, role = Role.RadioButton, onClick = onSelect)
                    .padding(vertical = 2.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                val ring = if (device.active) palette.accent else palette.border
                Box(
                    Modifier.size(20.dp).clip(CircleShape).border(1.6.dp, ring.toComposeColor(), CircleShape),
                    contentAlignment = Alignment.Center,
                ) {
                    if (device.active) Box(Modifier.size(10.dp).clip(CircleShape).background(palette.accent.toComposeColor()))
                }
                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    Text(
                        device.displayName,
                        color = palette.text.toComposeColor(),
                        fontSize = 14.sp,
                        fontWeight = FontWeight.Medium,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Text(
                        "${device.host.ifEmpty { "?" }}:${if (device.port > 0) device.port else "?"} · ${relativeDate(device.lastSeen)}",
                        color = palette.textDim.toComposeColor(),
                        fontSize = 12.sp,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
            Row(
                Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(6.dp, Alignment.End),
            ) {
                PanelChip("Rename", enabled = companionOn, onClick = onRename)
                PanelChip("Edit", enabled = companionOn, onClick = onEdit)
                PanelChip("Forget", enabled = companionOn, onClick = onForget)
            }
        }
    }
}

private fun relativeDate(ms: Long): String {
    if (ms <= 0) return "never connected"
    val d = Date(ms)
    return try {
        DateFormat.getDateInstance(DateFormat.SHORT).format(d)
    } catch (_: Exception) {
        d.toString()
    }
}
