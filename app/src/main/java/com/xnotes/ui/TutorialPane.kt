package com.xnotes.ui

import androidx.activity.compose.BackHandler
import androidx.annotation.StringRes
import androidx.compose.foundation.background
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
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.xnotes.R
import com.xnotes.ui.icons.XnotesIcons
import com.xnotes.ui.theme.LocalPalette
import com.xnotes.ui.theme.toComposeColor

/** One feature guide card. Bullets use separate string resources so translators can keep them scannable. */
private class TutorialCard(
    val icon: ImageVector,
    @param:StringRes val title: Int,
    @param:StringRes val summary: Int,
    val bullets: List<Int> = emptyList(),
)

/** A named group of feature cards under one short heading. */
private class TutorialGroup(
    @param:StringRes val title: Int,
    val cards: List<TutorialCard>,
)

/** One Preferences category and the guide copy that explains its settings. */
private class PreferenceGuide(
    val category: PrefCategory,
    @param:StringRes val summary: Int,
    val bullets: List<Int>,
)

private val quickStartSteps = listOf(
    R.string.tutorial_quick_step_1,
    R.string.tutorial_quick_step_2,
    R.string.tutorial_quick_step_3,
    R.string.tutorial_quick_step_4,
    R.string.tutorial_quick_step_5,
)

private val featureGroups = listOf(
    TutorialGroup(
        R.string.tutorial_group_create,
        listOf(
            TutorialCard(
                XnotesIcons.edit,
                R.string.tutorial_write_title,
                R.string.tutorial_write_summary,
                listOf(
                    R.string.tutorial_write_bullet_1,
                    R.string.tutorial_write_bullet_2,
                    R.string.tutorial_write_bullet_3,
                    R.string.tutorial_write_bullet_4,
                ),
            ),
            TutorialCard(
                XnotesIcons.bookOpen,
                R.string.tutorial_pages_title,
                R.string.tutorial_pages_summary,
                listOf(
                    R.string.tutorial_pages_bullet_1,
                    R.string.tutorial_pages_bullet_2,
                    R.string.tutorial_pages_bullet_3,
                    R.string.tutorial_pages_bullet_4,
                ),
            ),
            TutorialCard(
                XnotesIcons.folder,
                R.string.tutorial_home_title,
                R.string.tutorial_home_summary,
                listOf(
                    R.string.tutorial_home_bullet_1,
                    R.string.tutorial_home_bullet_2,
                    R.string.tutorial_home_bullet_3,
                    R.string.tutorial_home_bullet_4,
                ),
            ),
            TutorialCard(
                XnotesIcons.importDoc,
                R.string.tutorial_imports_title,
                R.string.tutorial_imports_summary,
                listOf(
                    R.string.tutorial_imports_bullet_1,
                    R.string.tutorial_imports_bullet_2,
                    R.string.tutorial_imports_bullet_3,
                    R.string.tutorial_imports_bullet_4,
                ),
            ),
        ),
    ),
    TutorialGroup(
        R.string.tutorial_group_study,
        listOf(
            TutorialCard(
                XnotesIcons.magicWand,
                R.string.tutorial_study_title,
                R.string.tutorial_study_summary,
                listOf(
                    R.string.tutorial_study_bullet_1,
                    R.string.tutorial_study_bullet_2,
                    R.string.tutorial_study_bullet_3,
                    R.string.tutorial_study_bullet_4,
                ),
            ),
            TutorialCard(
                XnotesIcons.chat,
                R.string.tutorial_ai_title,
                R.string.tutorial_ai_summary,
                listOf(
                    R.string.tutorial_ai_bullet_1,
                    R.string.tutorial_ai_bullet_2,
                    R.string.tutorial_ai_bullet_3,
                    R.string.tutorial_ai_bullet_4,
                    R.string.tutorial_ai_bullet_5,
                ),
            ),
            TutorialCard(
                XnotesIcons.sync,
                R.string.tutorial_sync_title,
                R.string.tutorial_sync_summary,
                listOf(
                    R.string.tutorial_sync_bullet_1,
                    R.string.tutorial_sync_bullet_2,
                    R.string.tutorial_sync_bullet_3,
                    R.string.tutorial_sync_bullet_4,
                ),
            ),
            TutorialCard(
                XnotesIcons.lock,
                R.string.tutorial_security_title,
                R.string.tutorial_security_summary,
                listOf(
                    R.string.tutorial_security_bullet_1,
                    R.string.tutorial_security_bullet_2,
                    R.string.tutorial_security_bullet_3,
                    R.string.tutorial_security_bullet_4,
                ),
            ),
        ),
    ),
    TutorialGroup(
        R.string.tutorial_group_help,
        listOf(
            TutorialCard(
                XnotesIcons.info,
                R.string.tutorial_help_title,
                R.string.tutorial_help_summary,
                listOf(
                    R.string.tutorial_help_bullet_1,
                    R.string.tutorial_help_bullet_2,
                    R.string.tutorial_help_bullet_3,
                    R.string.tutorial_help_bullet_4,
                ),
            ),
        ),
    ),
)

private val preferenceGuides = listOf(
    PreferenceGuide(
        PrefCategory.APPEARANCE,
        R.string.tutorial_pref_appearance_summary,
        listOf(
            R.string.tutorial_pref_appearance_bullet_1,
            R.string.tutorial_pref_appearance_bullet_2,
            R.string.tutorial_pref_appearance_bullet_3,
        ),
    ),
    PreferenceGuide(
        PrefCategory.TOOLBAR,
        R.string.tutorial_pref_toolbar_summary,
        listOf(
            R.string.tutorial_pref_toolbar_bullet_1,
            R.string.tutorial_pref_toolbar_bullet_2,
            R.string.tutorial_pref_toolbar_bullet_3,
            R.string.tutorial_pref_toolbar_bullet_4,
        ),
    ),
    PreferenceGuide(
        PrefCategory.PEN,
        R.string.tutorial_pref_pen_summary,
        listOf(
            R.string.tutorial_pref_pen_bullet_1,
            R.string.tutorial_pref_pen_bullet_2,
            R.string.tutorial_pref_pen_bullet_3,
            R.string.tutorial_pref_pen_bullet_4,
            R.string.tutorial_pref_pen_bullet_5,
        ),
    ),
    PreferenceGuide(
        PrefCategory.TOUCH,
        R.string.tutorial_pref_touch_summary,
        listOf(
            R.string.tutorial_pref_touch_bullet_1,
            R.string.tutorial_pref_touch_bullet_2,
            R.string.tutorial_pref_touch_bullet_3,
            R.string.tutorial_pref_touch_bullet_4,
        ),
    ),
    PreferenceGuide(
        PrefCategory.NOTES,
        R.string.tutorial_pref_notes_summary,
        listOf(
            R.string.tutorial_pref_notes_bullet_1,
            R.string.tutorial_pref_notes_bullet_2,
            R.string.tutorial_pref_notes_bullet_3,
        ),
    ),
    PreferenceGuide(
        PrefCategory.NEW_NOTES,
        R.string.tutorial_pref_new_notes_summary,
        listOf(
            R.string.tutorial_pref_new_notes_bullet_1,
            R.string.tutorial_pref_new_notes_bullet_2,
            R.string.tutorial_pref_new_notes_bullet_3,
            R.string.tutorial_pref_new_notes_bullet_4,
        ),
    ),
    PreferenceGuide(
        PrefCategory.TEXT,
        R.string.tutorial_pref_text_summary,
        listOf(
            R.string.tutorial_pref_text_bullet_1,
            R.string.tutorial_pref_text_bullet_2,
            R.string.tutorial_pref_text_bullet_3,
        ),
    ),
    PreferenceGuide(
        PrefCategory.HOME,
        R.string.tutorial_pref_home_summary,
        listOf(
            R.string.tutorial_pref_home_bullet_1,
            R.string.tutorial_pref_home_bullet_2,
            R.string.tutorial_pref_home_bullet_3,
            R.string.tutorial_pref_home_bullet_4,
            R.string.tutorial_pref_home_bullet_5,
        ),
    ),
    PreferenceGuide(
        PrefCategory.SYNC,
        R.string.tutorial_pref_sync_summary,
        listOf(
            R.string.tutorial_pref_sync_bullet_1,
            R.string.tutorial_pref_sync_bullet_2,
            R.string.tutorial_pref_sync_bullet_3,
            R.string.tutorial_pref_sync_bullet_4,
        ),
    ),
    PreferenceGuide(
        PrefCategory.OCR,
        R.string.tutorial_pref_ocr_summary,
        listOf(
            R.string.tutorial_pref_ocr_bullet_1,
            R.string.tutorial_pref_ocr_bullet_2,
            R.string.tutorial_pref_ocr_bullet_3,
            R.string.tutorial_pref_ocr_bullet_4,
        ),
    ),
    PreferenceGuide(
        PrefCategory.SECURITY,
        R.string.tutorial_pref_security_summary,
        listOf(
            R.string.tutorial_pref_security_bullet_1,
            R.string.tutorial_pref_security_bullet_2,
            R.string.tutorial_pref_security_bullet_3,
        ),
    ),
    PreferenceGuide(
        PrefCategory.DEVICE,
        R.string.tutorial_pref_device_summary,
        listOf(
            R.string.tutorial_pref_device_bullet_1,
            R.string.tutorial_pref_device_bullet_2,
            R.string.tutorial_pref_device_bullet_3,
            R.string.tutorial_pref_device_bullet_4,
        ),
    ),
)

/**
 * In-app guide reached from About. It explains what the app's main features and every Preferences
 * category are for, with an always-visible quick start and expandable category details. The first
 * card can replay the setup guide or open Preferences without touching existing notes.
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
                    .padding(start = 12.dp, end = 12.dp, bottom = 40.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                Text(
                    stringResource(R.string.tutorial_intro),
                    color = palette.textDim.toComposeColor(),
                    fontSize = 13.5.sp,
                    lineHeight = 20.sp,
                )
                SetupCard(editor, onOpenPreferences, onClose)

                TutorialHeading(R.string.tutorial_section_quick)
                QuickStartCard()

                TutorialHeading(R.string.tutorial_section_features)
                for (group in featureGroups) {
                    TutorialGroupTitle(group.title)
                    for (card in group.cards) {
                        TutorialCardView(
                            icon = card.icon,
                            title = stringResource(card.title),
                            summary = stringResource(card.summary),
                            bullets = card.bullets,
                        )
                    }
                }

                TutorialHeading(R.string.tutorial_section_prefs)
                Text(
                    stringResource(R.string.tutorial_prefs_intro),
                    color = palette.textDim.toComposeColor(),
                    fontSize = 13.5.sp,
                    lineHeight = 20.sp,
                )
                for (guide in preferenceGuides) {
                    TutorialCardView(
                        icon = guide.category.icon,
                        title = stringResource(guide.category.title),
                        summary = stringResource(guide.summary),
                        where = stringResource(
                            R.string.tutorial_preferences_path,
                            stringResource(guide.category.title),
                        ),
                        bullets = guide.bullets,
                        collapsible = true,
                    )
                }
                Spacer(Modifier.height(4.dp))
                SheetButton(
                    stringResource(R.string.tutorial_open_preferences),
                    Modifier.fillMaxWidth(),
                    ButtonKind.CONFIRM,
                ) { onOpenPreferences() }
            }
        }
    }
}

@Composable
private fun SetupCard(editor: Editor, onOpenPreferences: () -> Unit, onClose: () -> Unit) {
    val palette = LocalPalette.current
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
}

@Composable
private fun QuickStartCard() {
    val palette = LocalPalette.current
    val accent = palette.accent.toComposeColor()
    val ink = palette.text.toComposeColor()
    PanelCard(padding = PaddingValues(16.dp)) {
        Column(verticalArrangement = Arrangement.spacedBy(11.dp)) {
            quickStartSteps.forEachIndexed { index, step ->
                Row(
                    verticalAlignment = Alignment.Top,
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    Box(
                        Modifier.size(24.dp).clip(CircleShape).background(accent.copy(alpha = 0.16f)),
                        contentAlignment = Alignment.Center,
                    ) {
                        Text(
                            "${index + 1}",
                            color = accent,
                            fontSize = 12.sp,
                            fontWeight = FontWeight.Bold,
                        )
                    }
                    Text(
                        stringResource(step),
                        color = ink,
                        fontSize = 13.5.sp,
                        lineHeight = 20.sp,
                        modifier = Modifier.weight(1f).padding(top = 1.dp),
                    )
                }
            }
        }
    }
}

@Composable
private fun TutorialHeading(@StringRes title: Int) {
    val palette = LocalPalette.current
    Text(
        stringResource(title),
        color = palette.text.toComposeColor(),
        fontWeight = FontWeight.Bold,
        fontSize = 18.sp,
        modifier = Modifier.padding(top = 8.dp),
    )
}

@Composable
private fun TutorialGroupTitle(@StringRes title: Int) {
    val palette = LocalPalette.current
    Text(
        stringResource(title),
        color = palette.accent.toComposeColor(),
        fontWeight = FontWeight.Bold,
        fontSize = 13.sp,
        modifier = Modifier.padding(top = 2.dp),
    )
}

/**
 * One guide card. [collapsible] cards keep their one-line purpose visible and only reveal bullets
 * on tap, so the full Preferences reference stays easy to scan.
 */
@Composable
private fun TutorialCardView(
    icon: ImageVector,
    title: String,
    summary: String,
    where: String? = null,
    bullets: List<Int> = emptyList(),
    collapsible: Boolean = false,
) {
    val palette = LocalPalette.current
    val accent = palette.accent.toComposeColor()
    val ink = palette.text.toComposeColor()
    val dim = palette.textDim.toComposeColor()
    var expanded by rememberSaveable { mutableStateOf(!collapsible) }
    val header = if (collapsible) {
        Modifier
            .fillMaxWidth()
            .clip(MaterialTheme.shapes.small)
            .clickable(role = Role.Button) { expanded = !expanded }
            .padding(vertical = 2.dp)
    } else {
        Modifier.fillMaxWidth()
    }
    PanelCard(padding = PaddingValues(16.dp)) {
        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Row(
                header,
                verticalAlignment = Alignment.Top,
                horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                Icon(
                    icon,
                    null,
                    tint = accent,
                    modifier = Modifier.padding(top = 2.dp).size(22.dp),
                )
                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(5.dp)) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        Text(
                            title,
                            color = ink,
                            fontWeight = FontWeight.Bold,
                            fontSize = 16.sp,
                            modifier = Modifier.weight(1f),
                        )
                        if (collapsible) {
                            Text(
                                stringResource(
                                    if (expanded) R.string.tutorial_hide_details else R.string.tutorial_show_details,
                                ),
                                color = accent,
                                fontSize = 11.5.sp,
                                fontWeight = FontWeight.Medium,
                                maxLines = 1,
                            )
                            Icon(
                                if (expanded) XnotesIcons.chevronUp else XnotesIcons.chevronDown,
                                null,
                                tint = accent,
                                modifier = Modifier.size(18.dp),
                            )
                        }
                    }
                    if (where != null) {
                        Text(
                            where,
                            color = accent,
                            fontSize = 11.5.sp,
                            fontWeight = FontWeight.Medium,
                        )
                    }
                    Text(
                        summary,
                        color = dim,
                        fontSize = 13.5.sp,
                        lineHeight = 20.sp,
                    )
                }
            }
            if (expanded && bullets.isNotEmpty()) {
                Spacer(Modifier.height(2.dp))
                Column(
                    Modifier.padding(start = 34.dp),
                    verticalArrangement = Arrangement.spacedBy(7.dp),
                ) {
                    for (bullet in bullets) {
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            Box(
                                Modifier.padding(top = 7.dp).size(4.dp).clip(CircleShape).background(accent),
                            )
                            Text(
                                stringResource(bullet),
                                color = dim,
                                fontSize = 13.sp,
                                lineHeight = 19.sp,
                                modifier = Modifier.weight(1f),
                            )
                        }
                    }
                }
            }
        }
    }
}
