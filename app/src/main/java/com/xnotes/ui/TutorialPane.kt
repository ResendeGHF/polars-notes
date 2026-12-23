package com.xnotes.ui

import androidx.activity.compose.BackHandler
import androidx.annotation.StringRes
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.xnotes.R
import com.xnotes.ui.icons.XnotesIcons
import com.xnotes.ui.theme.LocalPalette
import com.xnotes.ui.theme.toComposeColor

private class TutorialSection(
    val icon: ImageVector,
    @StringRes val title: Int,
    @StringRes val body: Int,
)

private val tutorialSections = listOf(
    TutorialSection(XnotesIcons.edit, R.string.tutorial_write_title, R.string.tutorial_write_body),
    TutorialSection(XnotesIcons.folder, R.string.tutorial_organise_title, R.string.tutorial_organise_body),
    TutorialSection(XnotesIcons.importDoc, R.string.tutorial_imports_title, R.string.tutorial_imports_body),
    TutorialSection(XnotesIcons.magicWand, R.string.tutorial_study_title, R.string.tutorial_study_body),
    TutorialSection(XnotesIcons.lock, R.string.tutorial_security_title, R.string.tutorial_security_body),
    TutorialSection(XnotesIcons.settings, R.string.tutorial_prefs_title, R.string.tutorial_prefs_body),
    TutorialSection(XnotesIcons.info, R.string.tutorial_help_title, R.string.tutorial_help_body),
)

/**
 * In-app guide reached from About: how to use Polars and where the basic settings live.
 * The first card can replay the setup guide or open Preferences.
 */
@Composable
fun TutorialPane(editor: Editor, onOpenPreferences: () -> Unit, onClose: () -> Unit) {
    val palette = LocalPalette.current
    BackHandler(onBack = onClose)
    Box(Modifier.fillMaxSize(), contentAlignment = Alignment.TopCenter) {
        Column(Modifier.widthIn(max = 720.dp).fillMaxSize()) {
            Row(
                Modifier.fillMaxWidth().heightIn(min = 56.dp).padding(start = 4.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                IconButton(onClick = onClose) {
                    Icon(
                        XnotesIcons.prev,
                        stringResource(R.string.back),
                        tint = palette.text.toComposeColor(),
                        modifier = Modifier.size(24.dp),
                    )
                }
                Text(
                    stringResource(R.string.tutorial_title),
                    color = palette.text.toComposeColor(),
                    fontWeight = FontWeight.Bold,
                    fontSize = 20.sp,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            Column(
                Modifier.weight(1f).fillMaxWidth().verticalScroll(rememberScrollState())
                    .padding(start = 12.dp, end = 12.dp, bottom = 32.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                Text(
                    stringResource(R.string.tutorial_intro),
                    color = palette.textDim.toComposeColor(),
                    fontSize = 13.sp,
                )
                PanelCard(padding = PaddingValues(16.dp)) {
                    Row(verticalAlignment = Alignment.Top, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                        Icon(XnotesIcons.bookOpen, null, tint = palette.accent.toComposeColor(), modifier = Modifier.size(22.dp))
                        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                            Text(
                                stringResource(R.string.tutorial_setup_title),
                                color = palette.text.toComposeColor(),
                                fontWeight = FontWeight.Bold,
                                fontSize = 16.sp,
                            )
                            Text(
                                stringResource(R.string.tutorial_setup_body),
                                color = palette.textDim.toComposeColor(),
                                fontSize = 13.5.sp,
                                lineHeight = 20.sp,
                            )
                            Text(
                                stringResource(if (editor.browseRoot != null) R.string.tutorial_folder_ready else R.string.tutorial_folder_missing),
                                color = palette.textDim.toComposeColor(),
                                fontSize = 12.sp,
                            )
                        }
                    }
                    Spacer(Modifier.height(12.dp))
                    SheetButton(
                        stringResource(R.string.tutorial_setup_again),
                        Modifier.fillMaxWidth(),
                        ButtonKind.CONFIRM,
                    ) {
                        onClose()
                        editor.restartOnboarding()
                    }
                    Spacer(Modifier.height(8.dp))
                    SheetButton(
                        stringResource(R.string.tutorial_open_preferences),
                        Modifier.fillMaxWidth(),
                    ) { onOpenPreferences() }
                }
                for (section in tutorialSections) {
                    PanelCard(padding = PaddingValues(16.dp)) {
                        Row(verticalAlignment = Alignment.Top, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                            Icon(section.icon, null, tint = palette.accent.toComposeColor(), modifier = Modifier.size(22.dp))
                            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                Text(
                                    stringResource(section.title),
                                    color = palette.text.toComposeColor(),
                                    fontWeight = FontWeight.Bold,
                                    fontSize = 16.sp,
                                )
                                Text(
                                    stringResource(section.body),
                                    color = palette.textDim.toComposeColor(),
                                    fontSize = 13.5.sp,
                                    lineHeight = 20.sp,
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}
