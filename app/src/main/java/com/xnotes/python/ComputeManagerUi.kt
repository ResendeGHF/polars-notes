package com.xnotes.python

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Memory
import androidx.compose.material.icons.outlined.Terminal
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.xnotes.R
import com.xnotes.ui.ButtonKind
import com.xnotes.ui.MathCard
import com.xnotes.ui.ScanButton
import com.xnotes.ui.panelColors
import com.xnotes.ui.theme.LocalPalette
import com.xnotes.ui.theme.toComposeColor
import java.util.Locale

/** Colour of the live engine indicator shared by the tab-bar badge and the manager. */
internal fun engineBadgeColor(state: PythonEngineState): Color = when (state) {
    PythonEngineState.OFF -> Color(0xFF8C8C8C)
    PythonEngineState.STARTING, PythonEngineState.STOPPING -> Color(0xFFF2A900)
    PythonEngineState.READY -> Color(0xFF2E9E5B)
    PythonEngineState.RUNNING -> Color(0xFFE07A00)
    PythonEngineState.ERROR -> Color(0xFFD93025)
}

internal fun engineStateLabel(state: PythonEngineState): Int = when (state) {
    PythonEngineState.OFF -> R.string.compute_state_off
    PythonEngineState.STARTING -> R.string.compute_state_starting
    PythonEngineState.READY -> R.string.compute_state_ready
    PythonEngineState.RUNNING -> R.string.compute_state_running
    PythonEngineState.STOPPING -> R.string.compute_state_stopping
    PythonEngineState.ERROR -> R.string.compute_state_error
}

internal fun kernelStatusLabel(status: KernelStatus): Int = when (status) {
    KernelStatus.DORMANT -> R.string.compute_kernel_dormant
    KernelStatus.QUEUED -> R.string.compute_kernel_queued
    KernelStatus.RUNNING -> R.string.compute_kernel_running
    KernelStatus.READY -> R.string.compute_kernel_ready
    KernelStatus.STOPPING -> R.string.compute_kernel_stopping
    KernelStatus.ERROR -> R.string.compute_kernel_error
}

internal fun kernelStatusColor(status: KernelStatus): Color = when (status) {
    KernelStatus.DORMANT -> Color(0xFF8C8C8C)
    KernelStatus.QUEUED, KernelStatus.RUNNING -> Color(0xFFE07A00)
    KernelStatus.READY -> Color(0xFF2E9E5B)
    KernelStatus.STOPPING -> Color(0xFFF2A900)
    KernelStatus.ERROR -> Color(0xFFD93025)
}

internal fun formatRam(ramKb: Long): String =
    if (ramKb <= 0L) "0 MB" else String.format(Locale.US, "%.1f MB", ramKb / 1024.0)

/**
 * Compute & Process Manager content: the shared engine's state/RAM, master power switch and
 * one row per note kernel. Shown in a popover on tablets and a bottom sheet on phones.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun ComputeManagerPanel(
    modifier: Modifier = Modifier,
    onOpenNotebook: ((KernelSessionState) -> Unit)? = null,
) {
    val palette = LocalPalette.current
    val engine by ComputeManager.engine.collectAsState()
    val sessions by ComputeManager.sessions.collectAsState()
    val autoReclaim by ComputeManager.autoReclaimIdle.collectAsState()

    Column(
        modifier
            .heightIn(max = 540.dp)
            .verticalScroll(rememberScrollState()),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Box(
                Modifier.size(34.dp).clip(MaterialTheme.shapes.medium)
                    .background(palette.selectionBackground.toComposeColor()),
                contentAlignment = Alignment.Center,
            ) {
                Icon(Icons.Outlined.Terminal, null, tint = palette.selectionForeground.toComposeColor(), modifier = Modifier.size(18.dp))
            }
            Column(Modifier.weight(1f)) {
                Text(
                    stringResource(R.string.compute_title),
                    color = palette.text.toComposeColor(),
                    fontSize = 16.sp,
                    fontWeight = FontWeight.SemiBold,
                )
                Text(
                    stringResource(R.string.compute_subtitle),
                    color = palette.textDim.toComposeColor(),
                    fontSize = 11.sp,
                    maxLines = 2,
                )
            }
        }

        MathCard(Modifier.fillMaxWidth(), padding = 10.dp) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Box(Modifier.size(10.dp).clip(CircleShape).background(engineBadgeColor(engine.state)))
                Column(Modifier.weight(1f)) {
                    Text(
                        stringResource(R.string.compute_engine_state, stringResource(engineStateLabel(engine.state))),
                        color = palette.text.toComposeColor(),
                        fontSize = 13.sp,
                        fontWeight = FontWeight.SemiBold,
                    )
                    Text(
                        stringResource(
                            R.string.compute_engine_memory,
                            formatRam(engine.ramKb),
                            if (engine.memoryEstimated) stringResource(R.string.compute_estimated) else stringResource(R.string.compute_live),
                        ),
                        color = palette.textDim.toComposeColor(),
                        fontSize = 11.sp,
                        fontFamily = FontFamily.Monospace,
                    )
                }
                if (sessions.any { it.status == KernelStatus.RUNNING || it.status == KernelStatus.QUEUED }) {
                    Text(
                        stringResource(
                            R.string.compute_active_count,
                            sessions.count { it.status == KernelStatus.RUNNING || it.status == KernelStatus.QUEUED },
                        ),
                        color = Color(0xFFE07A00),
                        fontSize = 11.sp,
                        fontWeight = FontWeight.SemiBold,
                    )
                }
            }
            Spacer(Modifier.size(6.dp))
            engine.error?.takeIf { it.isNotBlank() }?.let { err ->
                Text(
                    err,
                    color = palette.danger.toComposeColor(),
                    fontSize = 11.sp,
                    maxLines = 3,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.padding(bottom = 6.dp),
                )
            }
            when (engine.state) {
                PythonEngineState.OFF, PythonEngineState.ERROR -> ScanButton(
                    label = stringResource(R.string.compute_start_engine),
                    modifier = Modifier.fillMaxWidth(),
                    icon = Icons.Outlined.Memory,
                    onClick = { ComputeManager.startEngine() },
                )
                PythonEngineState.STARTING -> ScanButton(
                    label = stringResource(R.string.compute_state_starting),
                    modifier = Modifier.fillMaxWidth(),
                    enabled = false,
                    loading = true,
                    onClick = {},
                )
                PythonEngineState.STOPPING -> ScanButton(
                    label = stringResource(R.string.compute_state_stopping),
                    modifier = Modifier.fillMaxWidth(),
                    enabled = false,
                    loading = true,
                    onClick = {},
                )
                PythonEngineState.READY, PythonEngineState.RUNNING -> ScanButton(
                    label = stringResource(R.string.compute_shutdown_engine),
                    modifier = Modifier.fillMaxWidth(),
                    kind = ButtonKind.DESTROY,
                    onClick = { ComputeManager.shutdownAll() },
                )
            }
            Spacer(Modifier.size(4.dp))
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    stringResource(R.string.compute_auto_reclaim),
                    color = palette.textDim.toComposeColor(),
                    fontSize = 11.sp,
                    modifier = Modifier.weight(1f),
                )
                Switch(
                    checked = autoReclaim,
                    onCheckedChange = { ComputeManager.setAutoReclaimIdle(it) },
                )
            }
        }

        Text(
            stringResource(R.string.compute_sessions_title),
            color = palette.textDim.toComposeColor(),
            fontSize = 10.sp,
            fontWeight = FontWeight.SemiBold,
            letterSpacing = 1.sp,
        )
        if (sessions.isEmpty()) {
            Text(
                stringResource(R.string.compute_no_sessions),
                color = palette.textDim.toComposeColor(),
                fontSize = 12.sp,
                modifier = Modifier.padding(vertical = 8.dp),
            )
        } else {
            for (session in sessions) {
                KernelSessionRow(session, engine.state, onOpenNotebook)
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun KernelSessionRow(
    session: KernelSessionState,
    engineState: PythonEngineState,
    onOpenNotebook: ((KernelSessionState) -> Unit)?,
) {
    val palette = LocalPalette.current
    val busy = session.status == KernelStatus.RUNNING || session.status == KernelStatus.QUEUED
    MathCard(Modifier.fillMaxWidth(), padding = 10.dp) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Box(Modifier.size(9.dp).clip(CircleShape).background(kernelStatusColor(session.status)))
            Column(Modifier.weight(1f)) {
                Text(
                    session.title.ifBlank { stringResource(R.string.python_notebook) },
                    color = palette.text.toComposeColor(),
                    fontSize = 13.sp,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Text(
                    stringResource(kernelStatusLabel(session.status)) +
                        (if (session.queuedCount > 0) " · ${session.queuedCount}" else ""),
                    color = palette.textDim.toComposeColor(),
                    fontSize = 10.sp,
                    fontFamily = FontFamily.Monospace,
                )
            }
            if (onOpenNotebook != null) {
                Text(
                    stringResource(R.string.compute_open),
                    color = palette.accent.toComposeColor(),
                    fontSize = 11.sp,
                    fontWeight = FontWeight.SemiBold,
                    modifier = Modifier
                        .clip(MaterialTheme.shapes.small)
                        .clickable(role = Role.Button) { onOpenNotebook(session) }
                        .padding(horizontal = 6.dp, vertical = 4.dp),
                )
            }
        }
        session.lastError?.takeIf { it.isNotBlank() }?.let { err ->
            Text(
                err,
                color = palette.danger.toComposeColor(),
                fontSize = 10.sp,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.padding(top = 4.dp),
            )
        }
        Row(
            Modifier.fillMaxWidth().padding(top = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            Text(
                stringResource(R.string.compute_allow_background),
                color = palette.textDim.toComposeColor(),
                fontSize = 11.sp,
                modifier = Modifier.weight(1f),
            )
            Switch(
                checked = session.allowBackground,
                onCheckedChange = { ComputeManager.setAllowBackground(session.key, it) },
            )
        }
        FlowRow(
            Modifier.fillMaxWidth().padding(top = 4.dp),
            horizontalArrangement = Arrangement.spacedBy(6.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            ComputeAction(
                stringResource(R.string.compute_start_wake),
                enabled = !busy && engineState != PythonEngineState.STARTING && engineState != PythonEngineState.STOPPING,
            ) { ComputeManager.resumeSession(session.key) }
            ComputeAction(
                stringResource(R.string.compute_stop_cancel),
                enabled = busy,
                danger = busy,
            ) { ComputeManager.cancelTasks(session.key) }
            ComputeAction(
                stringResource(R.string.compute_restart_memory),
                enabled = !busy && engineState != PythonEngineState.STARTING && engineState != PythonEngineState.STOPPING,
            ) { ComputeManager.restartSession(session.key) }
            ComputeAction(
                stringResource(R.string.compute_shutdown_session),
                enabled = !busy && (session.status != KernelStatus.DORMANT || engineState != PythonEngineState.OFF),
            ) { ComputeManager.shutdownSession(session.key) }
        }
    }
}

@Composable
private fun ComputeAction(
    label: String,
    enabled: Boolean,
    danger: Boolean = false,
    onClick: () -> Unit,
) {
    val palette = LocalPalette.current
    val shape = MaterialTheme.shapes.small
    val ink = when {
        !enabled -> palette.disabled.toComposeColor()
        danger -> palette.danger.toComposeColor()
        else -> palette.text.toComposeColor()
    }
    Box(
        Modifier
            .clip(shape)
            .background(panelColors().well)
            .border(1.dp, palette.border.toComposeColor(), shape)
            .clickable(enabled = enabled, role = Role.Button, onClick = onClick)
            .padding(horizontal = 8.dp, vertical = 6.dp),
    ) {
        Text(label, color = ink, fontSize = 11.sp, fontWeight = FontWeight.Medium, maxLines = 1)
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun ComputeManagerBottomSheet(
    onDismiss: () -> Unit,
    onOpenNotebook: ((KernelSessionState) -> Unit)? = null,
) {
    val sheetState = androidx.compose.material3.rememberModalBottomSheetState(skipPartiallyExpanded = true)
    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        containerColor = panelColors().sheet,
    ) {
        ComputeManagerPanel(
            modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 6.dp),
            onOpenNotebook = onOpenNotebook,
        )
        Spacer(Modifier.size(18.dp))
    }
}
