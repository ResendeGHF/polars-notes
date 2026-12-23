package com.xnotes.ui

import android.content.Intent
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.systemBarsPadding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.xnotes.R
import com.xnotes.core.model.PageSize
import com.xnotes.platform.AppIcons
import com.xnotes.platform.AppStorageDocumentsProvider
import com.xnotes.settings.Preferences
import com.xnotes.ui.icons.XnotesIcons
import com.xnotes.ui.theme.LocalPalette
import com.xnotes.ui.theme.NotesBrandFont
import com.xnotes.ui.theme.toComposeColor

private enum class OnboardingStep { WELCOME, STORAGE, APPEARANCE, WRITING, IMPORTS, OPTIONAL, DONE }

private val QUICK_STEPS = listOf(
    OnboardingStep.WELCOME,
    OnboardingStep.STORAGE,
    OnboardingStep.APPEARANCE,
    OnboardingStep.DONE,
)

private val FULL_STEPS = OnboardingStep.entries

/**
 * First-run setup guide in the Sponka style: a full-screen overlay with progress dots, Back and
 * Continue, a short welcome page, required storage selection, and editable basic preferences.
 * Existing installs with a saved notes root count as already set up; About can replay the guide.
 */
@Composable
fun Onboarding(editor: Editor) {
    val palette = LocalPalette.current
    val context = LocalContext.current
    var fullSetup by rememberSaveable { mutableStateOf(true) }
    val steps = if (fullSetup) FULL_STEPS else QUICK_STEPS
    var stepIndex by rememberSaveable { mutableStateOf(0) }
    val step = steps[stepIndex.coerceIn(steps.indices)]
    var prefs by remember { mutableStateOf(editor.preferences) }
    LaunchedEffect(editor.prefsVersion) { prefs = editor.preferences }
    fun updatePrefs(p: Preferences) {
        prefs = p
        editor.applyPreferences(p)
    }
    fun updateHome(p: Preferences) {
        prefs = p
        editor.applyHomePreferences(p)
    }
    var confirmSkip by remember { mutableStateOf(false) }
    val root = editor.browseRoot
    val appStorage = remember { AppStorageDocumentsProvider.treeUri(context).toString() }
    val pickFolder = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocumentTree()) { uri ->
        if (uri != null) {
            val flags = Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_WRITE_URI_PERMISSION
            runCatching { context.contentResolver.takePersistableUriPermission(uri, flags) }
            editor.updateBrowseRoot(uri.toString())
        }
    }
    val ready = root != null
    fun next() { if (stepIndex < steps.lastIndex) stepIndex++ }
    fun back() { if (stepIndex > 0) stepIndex-- }
    BackHandler(enabled = stepIndex > 0) { back() }

    Box(
        Modifier
            .fillMaxSize()
            .background(palette.bg.toComposeColor())
            .pointerInput(Unit) {} // keep touches off the screen underneath
            .systemBarsPadding()
            .imePadding(),
    ) {
        BoxWithConstraints(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
            Column(Modifier.fillMaxHeight().widthIn(max = 560.dp).fillMaxWidth()) {
                BoxWithConstraints(Modifier.weight(1f).fillMaxWidth()) {
                    Column(
                        Modifier
                            .fillMaxWidth()
                            .verticalScroll(rememberScrollState())
                            .heightIn(min = maxHeight)
                            .padding(24.dp),
                        verticalArrangement = Arrangement.spacedBy(12.dp, Alignment.CenterVertically),
                        horizontalAlignment = Alignment.CenterHorizontally,
                    ) {
                        Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                            when (step) {
                                OnboardingStep.WELCOME -> {
                                    val icon = remember { AppIcons.current(context) }
                                    Column(Modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally) {
                                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(14.dp)) {
                                            AppIconImage(icon, 64.dp, "Polars")
                                            Text(
                                                "Polars",
                                                color = palette.text.toComposeColor(),
                                                fontFamily = NotesBrandFont,
                                                fontWeight = FontWeight.Normal,
                                                fontSize = 30.sp,
                                                letterSpacing = 1.2.sp,
                                            )
                                        }
                                        Spacer(Modifier.height(16.dp))
                                        Text(
                                            stringResource(R.string.onboarding_welcome_text),
                                            color = palette.text.toComposeColor(),
                                            fontSize = 18.sp,
                                            textAlign = TextAlign.Center,
                                        )
                                        Spacer(Modifier.height(28.dp))
                                        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(16.dp)) {
                                            Column(
                                                Modifier.weight(1f),
                                                horizontalAlignment = Alignment.CenterHorizontally,
                                                verticalArrangement = Arrangement.spacedBy(10.dp),
                                            ) {
                                                SheetButton(
                                                    stringResource(R.string.onboarding_quick_setup),
                                                    Modifier.fillMaxWidth().border(1.dp, palette.border.toComposeColor(), MaterialTheme.shapes.medium),
                                                ) {
                                                    fullSetup = false
                                                    stepIndex = 1
                                                }
                                                Text(
                                                    stringResource(R.string.onboarding_quick_setup_text),
                                                    color = palette.textDim.toComposeColor(),
                                                    fontSize = 13.sp,
                                                    textAlign = TextAlign.Center,
                                                )
                                            }
                                            Column(
                                                Modifier.weight(1f),
                                                horizontalAlignment = Alignment.CenterHorizontally,
                                                verticalArrangement = Arrangement.spacedBy(10.dp),
                                            ) {
                                                SheetButton(
                                                    stringResource(R.string.onboarding_full_setup),
                                                    Modifier.fillMaxWidth(),
                                                    ButtonKind.CONFIRM,
                                                ) {
                                                    fullSetup = true
                                                    stepIndex = 1
                                                }
                                                Text(
                                                    stringResource(R.string.onboarding_full_setup_text),
                                                    color = palette.textDim.toComposeColor(),
                                                    fontSize = 13.sp,
                                                    textAlign = TextAlign.Center,
                                                )
                                            }
                                        }
                                        Spacer(Modifier.height(28.dp))
                                        Text(
                                            stringResource(R.string.onboarding_welcome_skip_note),
                                            color = palette.textDim.toComposeColor(),
                                            fontSize = 13.sp,
                                            textAlign = TextAlign.Center,
                                        )
                                    }
                                }

                                OnboardingStep.STORAGE -> {
                                    SetupTitle(stringResource(R.string.onboarding_storage_title))
                                    Row(
                                        Modifier.fillMaxWidth().height(IntrinsicSize.Min),
                                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                                    ) {
                                        SetupChoiceButton(
                                            XnotesIcons.folder,
                                            stringResource(R.string.choose_folder),
                                            selected = root != null && root != appStorage,
                                            modifier = Modifier.weight(1f).fillMaxHeight(),
                                        ) { pickFolder.launch(null) }
                                        SetupChoiceButton(
                                            XnotesIcons.database,
                                            stringResource(R.string.use_app_storage),
                                            selected = root == appStorage,
                                            modifier = Modifier.weight(1f).fillMaxHeight(),
                                        ) { editor.useInternalStorage() }
                                    }
                                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                                        Text(
                                            stringResource(R.string.onboarding_storage_folder_text),
                                            Modifier.weight(1f),
                                            color = palette.textDim.toComposeColor(),
                                            fontSize = 12.sp,
                                            textAlign = TextAlign.Center,
                                        )
                                        Text(
                                            stringResource(R.string.onboarding_storage_app_text),
                                            Modifier.weight(1f),
                                            color = palette.textDim.toComposeColor(),
                                            fontSize = 12.sp,
                                            textAlign = TextAlign.Center,
                                        )
                                    }
                                    Text(
                                        stringResource(R.string.onboarding_storage_note),
                                        color = palette.textDim.toComposeColor(),
                                        fontSize = 13.sp,
                                        textAlign = TextAlign.Center,
                                    )
                                }

                                OnboardingStep.APPEARANCE -> {
                                    SetupTitle(stringResource(R.string.pref_appearance))
                                    val themes = listOf(
                                        "system" to stringResource(R.string.theme_system),
                                        "dark" to stringResource(R.string.theme_dark),
                                        "light" to stringResource(R.string.theme_light),
                                        "oled" to stringResource(R.string.theme_oled),
                                    )
                                    PrefCard(
                                        listOf(
                                            choiceItem(stringResource(R.string.pref_theme), themes, prefs.uiAppearance) {
                                                updatePrefs(prefs.copy(uiAppearance = it))
                                            },
                                            switchItem(stringResource(R.string.pref_start_fullscreen), editor.fullscreen) {
                                                editor.setFullscreenPref(it)
                                                prefs = editor.preferences
                                            },
                                            switchItem(
                                                stringResource(R.string.pref_keep_screen_on_title),
                                                prefs.keepScreenOn,
                                                stringResource(R.string.pref_keep_screen_on_desc),
                                            ) { updatePrefs(prefs.copy(keepScreenOn = it)) },
                                        ),
                                    )
                                }

                                OnboardingStep.WRITING -> {
                                    SetupTitle(stringResource(R.string.onboarding_writing_title))
                                    val sizes = PageSize.entries.filter { it != PageSize.CUSTOM }.map { it to pageSizeLabel(it) }
                                    PrefCard(
                                        listOf(
                                            switchItem(
                                                stringResource(R.string.pref_draw_finger),
                                                prefs.fingerDraws,
                                                stringResource(R.string.pref_draw_finger_desc),
                                            ) { updatePrefs(prefs.copy(fingerDraws = it)) },
                                            choiceItem(stringResource(R.string.pref_page_size), sizes, prefs.defaultPageSize) {
                                                updatePrefs(prefs.copy(defaultPageSize = it))
                                            },
                                        ),
                                    )
                                }

                                OnboardingStep.IMPORTS -> {
                                    SetupTitle(stringResource(R.string.onboarding_imports_title))
                                    val pdfs = listOf(
                                        "ask" to stringResource(R.string.import_as_ask),
                                        "pdf" to stringResource(R.string.import_as_pdf),
                                        "note" to stringResource(R.string.import_as_note),
                                    )
                                    PrefCard(
                                        listOf(
                                            choiceItem(stringResource(R.string.pref_import_pdfs), pdfs, prefs.importPdfAs) {
                                                updateHome(prefs.copy(importPdfAs = it))
                                            },
                                            switchItem(
                                                stringResource(R.string.pref_auto_import_sdocx),
                                                prefs.autoImportSdocx,
                                                stringResource(R.string.pref_auto_import_sdocx_desc),
                                            ) { updateHome(prefs.copy(autoImportSdocx = it)) },
                                        ),
                                    )
                                }

                                OnboardingStep.OPTIONAL -> {
                                    SetupTitle(stringResource(R.string.onboarding_optional_title))
                                    Text(
                                        stringResource(R.string.onboarding_optional_text),
                                        color = palette.textDim.toComposeColor(),
                                        fontSize = 14.sp,
                                        textAlign = TextAlign.Center,
                                    )
                                    PrefCard(
                                        listOf(
                                            switchItem(
                                                stringResource(R.string.about_auto_updates),
                                                prefs.automaticUpdates,
                                                stringResource(R.string.about_auto_updates_desc),
                                            ) { updateHome(prefs.copy(automaticUpdates = it)) },
                                        ),
                                    )
                                }

                                OnboardingStep.DONE -> {
                                    SetupTitle(stringResource(R.string.onboarding_done_title))
                                    Text(
                                        stringResource(R.string.onboarding_done_text),
                                        color = palette.textDim.toComposeColor(),
                                        fontSize = 14.sp,
                                        textAlign = TextAlign.Center,
                                    )
                                }
                            }
                        }
                    }
                }

                val progression = steps.drop(1).dropLast(1)
                val current = progression.indexOf(step)
                if (current >= 0) {
                    val label = stringResource(R.string.onboarding_step, current + 1, progression.size)
                    ProgressDots(
                        current = current,
                        total = progression.size,
                        modifier = Modifier.align(Alignment.CenterHorizontally).padding(top = 8.dp).semantics { contentDescription = label },
                    )
                }

                if (step != OnboardingStep.WELCOME) {
                    Row(
                        Modifier.fillMaxWidth().padding(start = 12.dp, end = 24.dp, top = 12.dp, bottom = 16.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        if (stepIndex > 0) SheetButton(stringResource(R.string.onboarding_back)) { back() }
                        Spacer(Modifier.weight(1f))
                        if (step == OnboardingStep.DONE) {
                            SheetButton(stringResource(R.string.onboarding_finish), kind = ButtonKind.CONFIRM) {
                                editor.finishOnboarding()
                            }
                        } else {
                            SheetButton(stringResource(R.string.onboarding_skip)) { confirmSkip = true }
                            SheetButton(
                                stringResource(R.string.onboarding_continue),
                                kind = ButtonKind.CONFIRM,
                                enabled = step != OnboardingStep.STORAGE || ready,
                            ) { next() }
                        }
                    }
                }
            }
        }
    }

    if (confirmSkip) {
        SheetDialog(
            title = stringResource(R.string.onboarding_skip_title),
            text = stringResource(R.string.onboarding_skip_message),
            onDismiss = { confirmSkip = false },
            foot = {
                DialogButtons {
                    DialogButton(stringResource(R.string.cancel)) { confirmSkip = false }
                    DialogButton(stringResource(R.string.onboarding_skip_confirm)) {
                        confirmSkip = false
                        editor.finishOnboarding()
                    }
                }
            },
        )
    }
}

@Composable
private fun SetupTitle(text: String) {
    val palette = LocalPalette.current
    Text(
        text,
        color = palette.text.toComposeColor(),
        fontWeight = FontWeight.Bold,
        fontSize = 22.sp,
        textAlign = TextAlign.Center,
        modifier = Modifier.fillMaxWidth().padding(bottom = 4.dp),
    )
}

@Composable
private fun SetupChoiceButton(
    icon: ImageVector,
    label: String,
    selected: Boolean,
    modifier: Modifier = Modifier,
    onClick: () -> Unit,
) {
    val palette = LocalPalette.current
    val shape = MaterialTheme.shapes.medium
    val fill = if (selected) palette.selectionBackground.toComposeColor() else panelColors().card
    val ink = (if (selected) palette.selectionForeground else palette.text).toComposeColor()
    Column(
        modifier
            .clip(shape)
            .background(fill)
            .border(1.dp, (if (selected) palette.accent else palette.border).toComposeColor(), shape)
            .clickable(role = Role.Button, onClick = onClick)
            .padding(vertical = 16.dp, horizontal = 8.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Icon(icon, null, tint = ink, modifier = Modifier.size(24.dp))
        Text(label, color = ink, fontSize = 14.sp, fontWeight = FontWeight.Medium, textAlign = TextAlign.Center)
    }
}

/** Progress through the setup pages: current ring, passed accent dots, future border dots. */
@Composable
private fun ProgressDots(current: Int, total: Int, modifier: Modifier = Modifier) {
    val palette = LocalPalette.current
    Row(modifier, horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
        for (i in 0 until total) {
            Box(Modifier.size(16.dp), contentAlignment = Alignment.Center) {
                when {
                    i == current -> Canvas(Modifier.size(16.dp)) {
                        val accent = palette.accent.toComposeColor()
                        drawCircle(accent, radius = 7.dp.toPx(), style = Stroke(2.dp.toPx()))
                        drawCircle(accent, radius = 3.dp.toPx())
                    }
                    i < current -> Box(Modifier.size(8.dp).clip(CircleShape).background(palette.accent.toComposeColor()))
                    else -> Box(Modifier.size(8.dp).clip(CircleShape).border(1.dp, palette.border.toComposeColor(), CircleShape))
                }
            }
        }
    }
}
