package com.xnotes.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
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
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.xnotes.R
import com.xnotes.core.model.LeanFile
import com.xnotes.core.model.LeanProject
import com.xnotes.platform.LeanBackend
import com.xnotes.platform.MathlibInstallPhase
import com.xnotes.platform.MathlibSourcePhase
import com.xnotes.platform.MathlibPack
import com.xnotes.ui.icons.XnotesIcons
import com.xnotes.ui.theme.Palette
import com.xnotes.ui.theme.toComposeColor

/** Backend settings: default on-device built-in runtime (or :8080 loopback), or Companion PC/cloud. */
@Composable
internal fun LeanBackendDialog(
    currentUrl: String,
    currentMode: String,
    localRuntimeAvailable: Boolean,
    localRuntimeReason: String?,
    palette: Palette,
    onApply: (String, String) -> Unit,
    onDismiss: () -> Unit,
) {
    val context = LocalContext.current
    val packState by MathlibPack.installState.collectAsState()
    val sourceState by MathlibPack.sourceState.collectAsState()
    LaunchedEffect(Unit) { MathlibPack.refresh(context) }
    val initialUrl = remember { LeanBackend.normalizeEndpoint(currentUrl) }
    var url by remember { mutableStateOf(initialUrl) }
    var mode by remember {
        mutableStateOf(
            if (initialUrl.isEmpty()) LeanBackend.MODE_ON_DEVICE
            else LeanBackend.modeFor(initialUrl, currentMode),
        )
    }
    val error = LeanBackend.validationError(url)
    val normalized = LeanBackend.normalizeEndpoint(url)
    val valid = error == null &&
        !(mode == LeanBackend.MODE_ON_DEVICE && normalized.isEmpty() && !localRuntimeAvailable) &&
        !(mode == LeanBackend.MODE_COMPANION && normalized.isEmpty())

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.lean_backend_title)) },
        text = {
            Column(
                Modifier.fillMaxWidth().heightIn(max = 460.dp).verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Text(stringResource(R.string.lean_backend_subtitle), color = palette.textDim.toComposeColor(), fontSize = 11.5.sp, lineHeight = 16.sp)

                BackendModeCard(
                    title = stringResource(R.string.lean_backend_ondevice),
                    hint = stringResource(R.string.lean_backend_ondevice_hint),
                    selected = mode == LeanBackend.MODE_ON_DEVICE,
                    palette = palette,
                ) {
                    mode = LeanBackend.MODE_ON_DEVICE
                    if (localRuntimeAvailable) {
                        if (url.isNotBlank() && url != LeanBackend.ON_DEVICE_URL) url = ""
                    } else if (url != LeanBackend.ON_DEVICE_URL) {
                        url = LeanBackend.ON_DEVICE_URL
                    }
                }
                if (mode == LeanBackend.MODE_ON_DEVICE) {
                    if (localRuntimeAvailable) {
                        Text(
                            stringResource(R.string.lean_local_runtime_ready),
                            color = palette.accent.toComposeColor(),
                            fontSize = 10.5.sp,
                            lineHeight = 14.sp,
                        )
                    } else {
                        Text(
                            stringResource(R.string.lean_local_runtime_missing, localRuntimeReason ?: "runtime unavailable"),
                            color = palette.danger.toComposeColor(),
                            fontSize = 10.5.sp,
                            lineHeight = 14.sp,
                        )
                    }
                    Row(
                        Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(5.dp),
                    ) {
                        LeanDialogAction(
                            label = stringResource(R.string.lean_local_runtime_use),
                            palette = palette,
                            enabled = localRuntimeAvailable,
                        ) { url = "" }
                        LeanDialogAction(stringResource(R.string.lean_backend_use_ondevice), palette) {
                            url = LeanBackend.ON_DEVICE_URL
                        }
                    }
                    if (url.isNotBlank() || !localRuntimeAvailable) {
                        BackendSteps(text = stringResource(R.string.lean_backend_ondevice_steps), palette = palette)
                    }
                    Text(
                        stringResource(R.string.lean_backend_hybrid_hint),
                        color = palette.textDim.toComposeColor(),
                        fontSize = 10.5.sp,
                        lineHeight = 14.sp,
                    )
                }

                Column(
                    Modifier.fillMaxWidth().clip(RoundedCornerShape(8.dp))
                        .background(palette.surface.toComposeColor())
                        .border(1.dp, palette.border.toComposeColor(), RoundedCornerShape(8.dp))
                        .padding(8.dp),
                    verticalArrangement = Arrangement.spacedBy(5.dp),
                ) {
                    Text(
                        stringResource(R.string.lean_mathlib_title),
                        color = palette.text.toComposeColor(),
                        fontSize = 12.sp,
                        fontWeight = FontWeight.SemiBold,
                    )
                    Text(
                        stringResource(R.string.lean_mathlib_hint),
                        color = palette.textDim.toComposeColor(),
                        fontSize = 10.5.sp,
                        lineHeight = 14.sp,
                    )
                    when (packState.phase) {
                        MathlibInstallPhase.INSTALLED -> {
                            Text(
                                stringResource(R.string.lean_mathlib_installed, formatPackBytes(packState.bytesTotal)),
                                color = palette.accent.toComposeColor(),
                                fontSize = 10.5.sp,
                            )
                            LeanDialogAction(stringResource(R.string.lean_mathlib_remove), palette, danger = true) {
                                MathlibPack.remove(context)
                            }
                        }
                        MathlibInstallPhase.DOWNLOADING -> {
                            Text(
                                stringResource(
                                    R.string.lean_mathlib_downloading,
                                    packState.chunkIndex.coerceAtMost(packState.chunkCount),
                                    packState.chunkCount,
                                    formatPackBytes(packState.bytesDone),
                                    formatPackBytes(packState.bytesTotal),
                                ),
                                color = palette.accent.toComposeColor(),
                                fontSize = 10.5.sp,
                            )
                        }
                        MathlibInstallPhase.VERIFYING -> {
                            Text(stringResource(R.string.lean_mathlib_verifying), color = palette.accent.toComposeColor(), fontSize = 10.5.sp)
                        }
                        MathlibInstallPhase.FAILED -> {
                            Text(
                                stringResource(R.string.lean_mathlib_failed, packState.message ?: "unknown error"),
                                color = palette.danger.toComposeColor(),
                                fontSize = 10.5.sp,
                                lineHeight = 14.sp,
                            )
                            LeanDialogAction(stringResource(R.string.lean_mathlib_retry), palette) { MathlibPack.startInstall(context) }
                        }
                        MathlibInstallPhase.NOT_INSTALLED -> {
                            Text(stringResource(R.string.lean_mathlib_not_installed), color = palette.textDim.toComposeColor(), fontSize = 10.5.sp)
                            Row(horizontalArrangement = Arrangement.spacedBy(5.dp)) {
                                LeanDialogAction(stringResource(R.string.lean_mathlib_download), palette) { MathlibPack.startInstall(context) }
                            }
                        }
                    }
                    if (packState.phase == MathlibInstallPhase.INSTALLED) {
                        Text(
                            stringResource(R.string.lean_mathlib_sources_title),
                            color = palette.text.toComposeColor(),
                            fontSize = 11.sp,
                            fontWeight = FontWeight.Medium,
                        )
                        Text(
                            stringResource(R.string.lean_mathlib_sources_hint),
                            color = palette.textDim.toComposeColor(),
                            fontSize = 10.sp,
                            lineHeight = 13.sp,
                        )
                        when (sourceState.phase) {
                            MathlibSourcePhase.INSTALLED -> {
                                Text(
                                    stringResource(R.string.lean_mathlib_sources_installed),
                                    color = palette.accent.toComposeColor(),
                                    fontSize = 10.5.sp,
                                )
                                LeanDialogAction(stringResource(R.string.lean_mathlib_sources_remove), palette, danger = true) {
                                    MathlibPack.removeSources(context)
                                }
                            }
                            MathlibSourcePhase.DOWNLOADING -> {
                                Text(
                                    stringResource(
                                        R.string.lean_mathlib_sources_downloading,
                                        formatPackBytes(sourceState.bytesDone),
                                        formatPackBytes(sourceState.bytesTotal),
                                    ),
                                    color = palette.accent.toComposeColor(),
                                    fontSize = 10.5.sp,
                                )
                            }
                            MathlibSourcePhase.VERIFYING -> {
                                Text(stringResource(R.string.lean_mathlib_sources_verifying), color = palette.accent.toComposeColor(), fontSize = 10.5.sp)
                            }
                            MathlibSourcePhase.EXTRACTING -> {
                                Text(stringResource(R.string.lean_mathlib_sources_extracting), color = palette.accent.toComposeColor(), fontSize = 10.5.sp)
                            }
                            MathlibSourcePhase.FAILED -> {
                                Text(
                                    stringResource(R.string.lean_mathlib_sources_failed, sourceState.message ?: "unknown error"),
                                    color = palette.danger.toComposeColor(),
                                    fontSize = 10.5.sp,
                                    lineHeight = 14.sp,
                                )
                                LeanDialogAction(stringResource(R.string.lean_mathlib_retry), palette) { MathlibPack.startSourceInstall(context) }
                            }
                            MathlibSourcePhase.NOT_INSTALLED -> {
                                LeanDialogAction(stringResource(R.string.lean_mathlib_sources_download), palette) { MathlibPack.startSourceInstall(context) }
                            }
                        }
                    }
                }

                BackendModeCard(
                    title = stringResource(R.string.lean_backend_companion),
                    hint = stringResource(R.string.lean_backend_companion_hint),
                    selected = mode == LeanBackend.MODE_COMPANION,
                    palette = palette,
                ) {
                    mode = LeanBackend.MODE_COMPANION
                    if (url.isBlank() || url == LeanBackend.ON_DEVICE_URL) {
                        url = "wss://your-lean-server.example/websocket/mathlib"
                    }
                }
                if (mode == LeanBackend.MODE_COMPANION) {
                    BackendSteps(
                        text = stringResource(R.string.lean_backend_companion_steps),
                        palette = palette,
                    )
                    Row(horizontalArrangement = Arrangement.spacedBy(5.dp)) {
                        LeanDialogAction(stringResource(R.string.lean_backend_use_companion), palette) {
                            url = LeanBackend.LOCAL_FORWARD_URL
                        }
                    }
                    Text(
                        stringResource(R.string.lean_backend_lean4web_hint),
                        color = palette.textDim.toComposeColor(),
                        fontSize = 10.5.sp,
                        lineHeight = 14.sp,
                    )
                }

                Text(stringResource(R.string.lean_backend_url), color = palette.textDim.toComposeColor(), fontSize = 11.sp, fontWeight = FontWeight.Medium)
                LeanDialogTextField(
                    value = url,
                    onValueChange = { next ->
                        url = next.take(2048)
                        val nextUrl = LeanBackend.normalizeEndpoint(url)
                        if (nextUrl.isEmpty()) {
                            mode = LeanBackend.MODE_ON_DEVICE
                        } else if (mode == LeanBackend.MODE_ON_DEVICE && !LeanBackend.isLoopback(nextUrl)) {
                            mode = LeanBackend.MODE_COMPANION
                        }
                    },
                    placeholder = stringResource(
                        if (mode == LeanBackend.MODE_ON_DEVICE && localRuntimeAvailable) R.string.lean_server_local_placeholder
                        else R.string.lean_server_url,
                    ),
                    palette = palette,
                    modifier = Modifier.fillMaxWidth(),
                )
                if (error != null) {
                    Text(error, color = palette.danger.toComposeColor(), fontSize = 10.5.sp, lineHeight = 14.sp)
                }
            }
        },
        confirmButton = {
            TextButton(
                enabled = valid,
                onClick = {
                    val appliedMode = if (normalized.isEmpty()) LeanBackend.MODE_ON_DEVICE else mode
                    onApply(if (normalized.isEmpty()) "" else normalized, appliedMode)
                    onDismiss()
                },
            ) { Text(stringResource(R.string.lean_backend_apply)) }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text(stringResource(R.string.lean_cancel)) }
        },
    )
}

internal fun formatPackBytes(bytes: Long): String {
    if (bytes <= 0L) return "0 MB"
    val mb = bytes / (1024.0 * 1024.0)
    return if (mb >= 1024.0) String.format(java.util.Locale.US, "%.1f GB", mb / 1024.0)
    else String.format(java.util.Locale.US, "%.0f MB", mb)
}

@Composable
private fun BackendModeCard(
    title: String,
    hint: String,
    selected: Boolean,
    palette: Palette,
    onClick: () -> Unit,
) {
    Column(
        Modifier.fillMaxWidth().clip(RoundedCornerShape(8.dp))
            .background((if (selected) palette.selectionBackground else palette.surface).toComposeColor())
            .border(
                1.dp,
                (if (selected) palette.accent else palette.border).toComposeColor().copy(alpha = if (selected) 0.75f else 1f),
                RoundedCornerShape(8.dp),
            )
            .clickable(onClick = onClick)
            .padding(8.dp),
        verticalArrangement = Arrangement.spacedBy(2.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            Box(
                Modifier.size(8.dp).clip(RoundedCornerShape(4.dp))
                    .background((if (selected) palette.accent else palette.textDim).toComposeColor()),
            )
            Text(
                title,
                color = if (selected) palette.selectionForeground.toComposeColor() else palette.text.toComposeColor(),
                fontSize = 12.5.sp,
                fontWeight = FontWeight.SemiBold,
            )
        }
        Text(hint, color = palette.textDim.toComposeColor(), fontSize = 10.5.sp, lineHeight = 14.sp)
    }
}

@Composable
private fun BackendSteps(text: String, palette: Palette) {
    Box(
        Modifier.fillMaxWidth().clip(RoundedCornerShape(7.dp)).background(palette.paper.toComposeColor())
            .border(1.dp, palette.border.toComposeColor(), RoundedCornerShape(7.dp)).padding(8.dp),
    ) {
        Text(
            text,
            color = palette.text.toComposeColor(),
            fontSize = 10.5.sp,
            lineHeight = 15.sp,
            fontFamily = FontFamily.Monospace,
        )
    }
}

@Composable
internal fun LeanDialogTextField(
    value: String,
    onValueChange: (String) -> Unit,
    placeholder: String,
    palette: Palette,
    modifier: Modifier = Modifier,
) {
    Box(
        modifier.height(36.dp).clip(RoundedCornerShape(8.dp))
            .background(palette.surface.toComposeColor())
            .border(1.dp, palette.border.toComposeColor(), RoundedCornerShape(8.dp))
            .padding(horizontal = 8.dp),
        contentAlignment = Alignment.CenterStart,
    ) {
        BasicTextField(
            value = value,
            onValueChange = onValueChange,
            singleLine = true,
            textStyle = TextStyle(color = palette.text.toComposeColor(), fontSize = 12.sp),
            cursorBrush = SolidColor(palette.accent.toComposeColor()),
            modifier = Modifier.fillMaxWidth(),
            decorationBox = { inner ->
                if (value.isEmpty()) {
                    Text(placeholder, color = palette.textDim.toComposeColor(), fontSize = 11.5.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
                inner()
            },
        )
    }
}

@Composable
internal fun LeanDialogAction(
    label: String,
    palette: Palette,
    enabled: Boolean = true,
    danger: Boolean = false,
    onClick: () -> Unit,
) {
    val fg = when {
        !enabled -> palette.disabled
        danger -> palette.danger
        else -> palette.text
    }
    Box(
        Modifier.height(28.dp).clip(RoundedCornerShape(8.dp))
            .background((if (danger) palette.surface else palette.panel).toComposeColor())
            .border(1.dp, (if (danger && enabled) palette.danger else palette.border).toComposeColor().copy(alpha = if (enabled) 1f else 0.45f), RoundedCornerShape(8.dp))
            .clickable(enabled = enabled, onClick = onClick)
            .padding(horizontal = 8.dp),
        contentAlignment = Alignment.Center,
    ) {
        Text(label, color = fg.toComposeColor(), fontSize = 10.5.sp, maxLines = 1)
    }
}
