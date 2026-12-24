package com.xnotes.ui

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.widget.Toast
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.PressInteraction
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Info
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Switch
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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.xnotes.R
import com.xnotes.platform.AppIconChoice
import com.xnotes.platform.AppIcons
import com.xnotes.ui.icons.XnotesIcons
import com.xnotes.ui.theme.LocalPalette
import com.xnotes.ui.theme.toComposeColor
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

private const val POLARS_REPO_URL = "https://github.com/ResendeGHF/polars-notes"
private const val MIN_FILL_MS = 120L

/**
 * The About backstage pane: app identity + the one place that points users back at the
 * project. Since the app ships with no accounts or telemetry, these links are the only
 * feedback channel. The bug/feature links open GitHub's new-issue form with the body
 * pre-filled (app version + device + OS for bug reports). Back from here returns to Home.
 */
@Composable
fun AboutPane(editor: Editor, onOpenPreferences: () -> Unit = {}) {
    val palette = LocalPalette.current
    val ctx = LocalContext.current
    val updateState by com.xnotes.platform.UpdateManager.state.collectAsState()

    var wikiOpen by remember { mutableStateOf(false) }
    if (wikiOpen) {
        WikiPane(
            editor,
            onOpenPreferences = { wikiOpen = false; onOpenPreferences() },
            onRunSetup = { wikiOpen = false; editor.restartOnboarding() },
            onStartTutorial = { wikiOpen = false; editor.startInteractiveTutorial() },
            onClose = { wikiOpen = false },
        )
        return
    }

    var licensesOpen by remember { mutableStateOf(false) }
    if (licensesOpen) {
        OpenSourceLicensesPane(onClose = { licensesOpen = false })
        return
    }

    var icon by remember { mutableStateOf(AppIcons.currentChoice(ctx)) }
    var picking by remember { mutableStateOf(false) }
    val openPicker = remember { { picking = true } }
    val version = remember {
        runCatching {
            val pi = ctx.packageManager.getPackageInfo(ctx.packageName, 0)
            val code = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) pi.longVersionCode else pi.versionCode.toLong()
            "${pi.versionName} ($code)"
        }.getOrDefault("")
    }

    fun open(url: String) {
        runCatching {
            ctx.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url)).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
        }
    }

    Column(
        Modifier.fillMaxSize().verticalScroll(rememberScrollState()),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Column(
            Modifier.widthIn(max = 420.dp).fillMaxWidth().padding(top = 16.dp, bottom = 28.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            AppIconImage(icon, 72.dp, "Polars", Modifier.holdForIconPicker(openPicker))
            Spacer(Modifier.height(16.dp))
            Text("Polars", color = palette.text.toComposeColor(), fontWeight = FontWeight.Bold, fontSize = 22.sp)
            Spacer(Modifier.height(5.dp))
            Text(
                stringResource(R.string.about_fork_tagline),
                color = palette.textDim.toComposeColor(), fontSize = 13.sp, textAlign = TextAlign.Center,
            )
            if (version.isNotEmpty()) {
                Spacer(Modifier.height(8.dp))
                // Tap to copy, so a version string is easy to paste into a report.
                Tooltip(stringResource(R.string.copy_version)) {
                    val copied = stringResource(R.string.version_copied)
                    Row(
                        Modifier.clickable { copyVersion(ctx, version, copied) }.padding(horizontal = 8.dp, vertical = 4.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(stringResource(R.string.version_n, version), color = palette.textDim.toComposeColor(), fontSize = 12.sp)
                        Spacer(Modifier.width(6.dp))
                        Icon(XnotesIcons.copy, stringResource(R.string.copy_version), tint = palette.textDim.toComposeColor(), modifier = Modifier.size(12.dp))
                    }
                }
            }

            Spacer(Modifier.height(24.dp))

            Text(stringResource(R.string.about_learn), color = palette.text.toComposeColor(), fontWeight = FontWeight.Bold, fontSize = 16.sp)
            Spacer(Modifier.height(12.dp))
            Row(
                Modifier.fillMaxWidth().height(IntrinsicSize.Min),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                AboutButton(XnotesIcons.magicWand, stringResource(R.string.about_tutorial)) {
                    editor.startInteractiveTutorial()
                }
                AboutButton(
                    XnotesIcons.bookOpen, stringResource(R.string.about_wiki),
                    modifier = Modifier.tutorialAnchor(editor, TutorialAnchor.ABOUT_WIKI),
                ) {
                    wikiOpen = true
                }
            }

            Spacer(Modifier.height(28.dp))

            // Auto-update toggle and manual check, backed by GitHub Releases.
            Text(stringResource(R.string.about_updates), color = palette.text.toComposeColor(), fontWeight = FontWeight.Bold, fontSize = 16.sp)
            Spacer(Modifier.height(10.dp))
            Row(
                Modifier.fillMaxWidth().padding(horizontal = 4.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Column(Modifier.weight(1f)) {
                    Text(
                        stringResource(R.string.about_auto_updates),
                        color = palette.text.toComposeColor(),
                        fontSize = 13.sp,
                        fontWeight = FontWeight.Medium,
                    )
                    Spacer(Modifier.height(2.dp))
                    Text(
                        stringResource(R.string.about_auto_updates_desc),
                        color = palette.textDim.toComposeColor(),
                        fontSize = 11.5.sp,
                        lineHeight = 15.sp,
                    )
                }
                Spacer(Modifier.width(10.dp))
                Switch(
                    checked = editor.automaticUpdates,
                    onCheckedChange = { editor.setAutomaticUpdates(it) },
                )
            }
            Spacer(Modifier.height(10.dp))
            val ready = updateState as? com.xnotes.platform.UpdateState.Ready
            Row(
                Modifier.fillMaxWidth().height(IntrinsicSize.Min),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                AboutButton(
                    icon = if (ready != null) XnotesIcons.download else XnotesIcons.sync,
                    label = stringResource(if (ready != null) R.string.about_install_update else R.string.about_check_updates),
                ) {
                    if (ready != null) com.xnotes.platform.UpdateManager.install(ctx, ready.apk)
                    else com.xnotes.platform.UpdateManager.checkForUpdates(ctx, manual = true)
                }
            }
            when (val st = updateState) {
                is com.xnotes.platform.UpdateState.Checking -> {
                    Spacer(Modifier.height(10.dp))
                    Text(
                        stringResource(R.string.update_checking),
                        color = palette.textDim.toComposeColor(), fontSize = 12.sp, textAlign = TextAlign.Center,
                        modifier = Modifier.fillMaxWidth(),
                    )
                }
                is com.xnotes.platform.UpdateState.Downloading -> {
                    Spacer(Modifier.height(10.dp))
                    Text(
                        stringResource(R.string.update_downloading, st.release.displayVersion, (st.progress * 100f).toInt().coerceIn(0, 100)),
                        color = palette.textDim.toComposeColor(), fontSize = 12.sp, textAlign = TextAlign.Center,
                        modifier = Modifier.fillMaxWidth(),
                    )
                    Spacer(Modifier.height(6.dp))
                    LinearProgressIndicator(
                        progress = { st.progress },
                        modifier = Modifier.fillMaxWidth().height(4.dp).clip(CircleShape),
                        color = palette.accent.toComposeColor(),
                        trackColor = palette.border.toComposeColor(),
                    )
                }
                is com.xnotes.platform.UpdateState.UpToDate -> {
                    Spacer(Modifier.height(10.dp))
                    Text(
                        stringResource(R.string.update_up_to_date, st.currentVersion),
                        color = palette.textDim.toComposeColor(), fontSize = 12.sp, textAlign = TextAlign.Center,
                        modifier = Modifier.fillMaxWidth(),
                    )
                }
                is com.xnotes.platform.UpdateState.Ready -> {
                    Spacer(Modifier.height(10.dp))
                    Text(
                        stringResource(R.string.update_ready, st.release.displayVersion),
                        color = palette.textDim.toComposeColor(), fontSize = 12.sp, textAlign = TextAlign.Center,
                        modifier = Modifier.fillMaxWidth(),
                    )
                }
                is com.xnotes.platform.UpdateState.Failed -> {
                    Spacer(Modifier.height(10.dp))
                    Text(
                        st.message,
                        color = palette.danger.toComposeColor(), fontSize = 12.sp, textAlign = TextAlign.Center,
                        modifier = Modifier.fillMaxWidth().padding(horizontal = 8.dp),
                    )
                }
                else -> Unit
            }

            Spacer(Modifier.height(28.dp))
            
            // Draw more attention to open source licenses
            Text(stringResource(R.string.about_legal), color = palette.text.toComposeColor(), fontWeight = FontWeight.Bold, fontSize = 16.sp)
            Spacer(Modifier.height(14.dp))
            Row(
                Modifier.fillMaxWidth().height(IntrinsicSize.Min),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                AboutButton(Icons.Outlined.Info, stringResource(R.string.about_open_source_licenses)) {
                    licensesOpen = true
                }
            }

            Spacer(Modifier.height(28.dp))
            
            // Contributors
            Text(stringResource(R.string.about_contributors), color = palette.text.toComposeColor(), fontWeight = FontWeight.Bold, fontSize = 16.sp)
            Spacer(Modifier.height(14.dp))
            Text(
                stringResource(R.string.about_contributors_names),
                color = palette.textDim.toComposeColor(), fontSize = 13.sp, textAlign = TextAlign.Center,
            )

            Spacer(Modifier.height(36.dp))
            
            // Quiet, single-line links for repos
            Row(
                Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.Center,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(stringResource(R.string.about_github_repo), color = palette.textDim.toComposeColor(), fontSize = 12.sp)
                Text("Polars", color = palette.accent.toComposeColor(), fontSize = 12.sp, fontWeight = FontWeight.Medium, modifier = Modifier.clickable { open(POLARS_REPO_URL) }.padding(4.dp))
            }
        }
    }
    if (picking) IconPicker(icon, onPick = { picked ->
        AppIcons.applyChoice(ctx, picked)
        icon = picked
        editor.appIconChanged()
    }, onDismiss = { picking = false })
}

/** A link button: line glyph above a label. Fills with the selection container while pressed. */
@Composable
private fun RowScope.AboutButton(icon: ImageVector, label: String, modifier: Modifier = Modifier, onClick: () -> Unit) {
    val palette = LocalPalette.current
    val interaction = remember { MutableInteractionSource() }
    // Keep the pressed fill visible for a minimum time so even a millisecond tap registers.
    var pressed by remember { mutableStateOf(false) }
    LaunchedEffect(interaction) {
        val scope = this
        var pressedAt = 0L
        var clearJob: Job? = null
        interaction.interactions.collect { event ->
            when (event) {
                is PressInteraction.Press -> {
                    clearJob?.cancel()
                    pressedAt = System.currentTimeMillis()
                    pressed = true
                }
                is PressInteraction.Release, is PressInteraction.Cancel -> {
                    val remaining = MIN_FILL_MS - (System.currentTimeMillis() - pressedAt)
                    clearJob?.cancel()
                    clearJob = scope.launch {
                        if (remaining > 0) delay(remaining)
                        pressed = false
                    }
                }
            }
        }
    }
    val accent = palette.accent.toComposeColor()
    val onAccent = palette.selectionForeground.toComposeColor()
    Column(
        Modifier
            .weight(1f)
            .fillMaxHeight()
            .then(modifier)
            .clip(MaterialTheme.shapes.medium)
            .background(if (pressed) palette.selectionBackground.toComposeColor() else Color.Transparent)
            .border(1.dp, if (pressed) accent else palette.border.toComposeColor(), MaterialTheme.shapes.medium)
            .clickable(interactionSource = interaction, indication = null, onClick = onClick)
            .padding(vertical = 14.dp, horizontal = 8.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center,
    ) {
        Icon(icon, null, tint = if (pressed) onAccent else accent, modifier = Modifier.size(22.dp))
        Spacer(Modifier.height(8.dp))
        Text(
            label,
            color = if (pressed) onAccent else palette.text.toComposeColor(),
            fontSize = 12.sp, lineHeight = 14.sp, textAlign = TextAlign.Center,
        )
    }
}

private fun copyVersion(ctx: Context, version: String, copiedMessage: String) {
    runCatching {
        val clip = ctx.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
        clip.setPrimaryClip(ClipData.newPlainText("Polars version", "Polars $version"))
        Toast.makeText(ctx, copiedMessage, Toast.LENGTH_SHORT).show()
    }
}


