package com.xnotes.ui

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
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.xnotes.R
import com.xnotes.platform.LatexAiConfig
import com.xnotes.platform.LatexAiKeys
import com.xnotes.platform.LatexAiProvider
import com.xnotes.settings.LlmModel
import com.xnotes.settings.Preferences
import com.xnotes.ui.theme.LocalPalette
import com.xnotes.ui.theme.toComposeColor

/**
 * Settings → OCR's vision/LLM section: named, saved models plus the two default roles.
 * Keys are read and written by [LatexAiKeys] keyed by each profile's id, never through
 * preferences or backups.
 */
@Composable
internal fun LlmSettingsControls(prefs: Preferences, update: (Preferences) -> Unit) {
    val context = LocalContext.current
    val palette = LocalPalette.current
    val models = prefs.llmModels
    val lightId = models.firstOrNull { it.id == prefs.llmLightDefaultId }?.id ?: models.firstOrNull()?.id.orEmpty()
    val reasoningId = models.firstOrNull { it.id == prefs.llmReasoningDefaultId }?.id ?: models.firstOrNull()?.id.orEmpty()
    var adding by remember { mutableStateOf(false) }
    var editing by remember { mutableStateOf<LlmModel?>(null) }
    var deleting by remember { mutableStateOf<LlmModel?>(null) }

    fun saveModel(saved: LlmModel) {
        val updated = prefs.llmModels.toMutableList()
        val index = updated.indexOfFirst { it.id == saved.id }
        if (index >= 0) updated[index] = saved else updated.add(saved)
        val ids = updated.mapTo(HashSet()) { it.id }
        val firstAdded = prefs.llmModels.isEmpty()
        val fallback = updated.firstOrNull()?.id.orEmpty()
        val light = when {
            prefs.llmLightDefaultId in ids && !firstAdded -> prefs.llmLightDefaultId
            firstAdded -> saved.id
            else -> fallback
        }
        val reasoning = when {
            prefs.llmReasoningDefaultId in ids && !firstAdded -> prefs.llmReasoningDefaultId
            firstAdded -> saved.id
            else -> fallback
        }
        update(prefs.copy(
            llmModels = updated,
            llmLightDefaultId = light,
            llmReasoningDefaultId = reasoning,
        ))
    }

    Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Text(
            stringResource(R.string.llm_defaults_section),
            color = palette.text.toComposeColor(),
            fontWeight = FontWeight.Bold,
            fontSize = 14.sp,
        )
        DefaultModelPicker(
            label = stringResource(R.string.llm_light_default),
            description = stringResource(R.string.llm_light_default_desc),
            models = models,
            selectedId = lightId,
            onSelect = { id -> update(prefs.copy(llmLightDefaultId = id)) },
        )
        DefaultModelPicker(
            label = stringResource(R.string.llm_reasoning_default),
            description = stringResource(R.string.llm_reasoning_default_desc),
            models = models,
            selectedId = reasoningId,
            onSelect = { id -> update(prefs.copy(llmReasoningDefaultId = id)) },
        )
        HorizontalDivider(color = palette.border.toComposeColor(), modifier = Modifier.padding(vertical = 2.dp))
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Text(
                stringResource(R.string.llm_models_section),
                color = palette.text.toComposeColor(),
                fontWeight = FontWeight.Bold,
                fontSize = 14.sp,
                modifier = Modifier.weight(1f),
            )
            PrefTextButton(stringResource(R.string.llm_add_model)) { adding = true }
        }
        if (models.isEmpty()) {
            Text(
                stringResource(R.string.llm_no_models),
                color = palette.textDim.toComposeColor(),
                fontSize = 13.sp,
                modifier = Modifier.padding(horizontal = 4.dp, vertical = 4.dp),
            )
        } else {
            for (model in models) {
                LlmModelCard(
                    model = model,
                    isLight = model.id == lightId,
                    isReasoning = model.id == reasoningId,
                    onEdit = { editing = model },
                    onDelete = { deleting = model },
                )
            }
        }
    }

    if (adding || editing != null) {
        LlmModelDialog(
            existing = editing,
            onDismiss = { adding = false; editing = null },
            onSave = { saved ->
                saveModel(saved)
                adding = false
                editing = null
            },
        )
    }

    deleting?.let { target ->
        SheetDialog(
            title = stringResource(R.string.llm_delete_confirm_title, target.name),
            onDismiss = { deleting = null },
            text = stringResource(R.string.llm_delete_confirm_body),
            foot = {
                ConfirmButtons(stringResource(R.string.delete), { deleting = null }, kind = ButtonKind.DESTROY) {
                    val remaining = prefs.llmModels.filterNot { it.id == target.id }
                    LatexAiKeys.remove(context, target.id)
                    val fallback = remaining.firstOrNull()?.id.orEmpty()
                    update(prefs.copy(
                        llmModels = remaining,
                        llmLightDefaultId = if (prefs.llmLightDefaultId == target.id) fallback else prefs.llmLightDefaultId,
                        llmReasoningDefaultId = if (prefs.llmReasoningDefaultId == target.id) fallback else prefs.llmReasoningDefaultId,
                    ))
                    deleting = null
                }
            },
        )
    }
}

@Composable
private fun DefaultModelPicker(
    label: String,
    description: String,
    models: List<LlmModel>,
    selectedId: String,
    onSelect: (String) -> Unit,
) {
    val palette = LocalPalette.current
    val shape = MaterialTheme.shapes.medium
    Column(
        Modifier
            .fillMaxWidth()
            .clip(shape)
            .background(panelColors().card)
            .border(1.dp, palette.border.toComposeColor(), shape)
            .padding(12.dp),
        verticalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        Text(label, color = palette.accent.toComposeColor(), fontWeight = FontWeight.Medium, fontSize = 14.sp)
        Text(description, color = palette.textDim.toComposeColor(), fontSize = 12.sp)
        if (models.isEmpty()) {
            Text(stringResource(R.string.llm_no_models), color = palette.textDim.toComposeColor(), fontSize = 13.sp)
        } else {
            Spacer(Modifier.height(2.dp))
            val selected = models.firstOrNull { it.id == selectedId } ?: models.first()
            OptionDropdown(models.map { it.id to it.name }, selected.id, onSelect = onSelect)
            Text(llmModelSummary(selected), color = palette.textDim.toComposeColor(), fontSize = 12.sp)
        }
    }
}

@Composable
private fun LlmModelCard(
    model: LlmModel,
    isLight: Boolean,
    isReasoning: Boolean,
    onEdit: () -> Unit,
    onDelete: () -> Unit,
) {
    val palette = LocalPalette.current
    val shape = MaterialTheme.shapes.medium
    Column(
        Modifier
            .fillMaxWidth()
            .clip(shape)
            .background(panelColors().card)
            .border(1.dp, palette.border.toComposeColor(), shape)
            .padding(start = 12.dp, end = 4.dp, top = 8.dp, bottom = 8.dp),
        verticalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text(
                    model.name,
                    color = palette.text.toComposeColor(),
                    fontWeight = FontWeight.Medium,
                    fontSize = 15.sp,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Text(
                    llmModelSummary(model),
                    color = palette.textDim.toComposeColor(),
                    fontSize = 12.sp,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            PrefTextButton(stringResource(R.string.edit), onClick = onEdit)
            PrefTextButton(stringResource(R.string.delete), color = palette.danger.toComposeColor(), onClick = onDelete)
        }
        if (isLight || isReasoning) {
            RoleBadges(isLight = isLight, isReasoning = isReasoning)
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun RoleBadges(isLight: Boolean, isReasoning: Boolean) {
    val palette = LocalPalette.current
    val shape = MaterialTheme.shapes.small
    FlowRow(
        Modifier.padding(start = 0.dp, end = 8.dp, bottom = 2.dp),
        horizontalArrangement = Arrangement.spacedBy(6.dp),
        verticalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        if (isLight) {
            Text(
                stringResource(R.string.llm_light_default),
                color = palette.selectionForeground.toComposeColor(),
                fontSize = 11.5.sp,
                fontWeight = FontWeight.Medium,
                modifier = Modifier
                    .clip(shape)
                    .background(palette.selectionBackground.toComposeColor())
                    .padding(horizontal = 8.dp, vertical = 3.dp),
            )
        }
        if (isReasoning) {
            Text(
                stringResource(R.string.llm_reasoning_default),
                color = palette.selectionForeground.toComposeColor(),
                fontSize = 11.5.sp,
                fontWeight = FontWeight.Medium,
                modifier = Modifier
                    .clip(shape)
                    .background(palette.selectionBackground.toComposeColor())
                    .padding(horizontal = 8.dp, vertical = 3.dp),
            )
        }
    }
}

@Composable
internal fun llmModelSummary(model: LlmModel): String {
    val provider = LatexAiProvider.ofId(model.provider)
    val providerLabel = when (provider) {
        LatexAiProvider.GEMINI -> stringResource(R.string.llm_provider_gemini)
        LatexAiProvider.OPENAI -> stringResource(R.string.llm_provider_openai)
        LatexAiProvider.ANTHROPIC -> stringResource(R.string.llm_provider_claude)
        LatexAiProvider.CUSTOM -> stringResource(R.string.latex_ai_custom)
    }
    val modelName = model.model.trim().ifEmpty {
        if (provider == LatexAiProvider.CUSTOM) stringResource(R.string.llm_model_unset) else LatexAiConfig.defaultModel(provider)
    }
    return "$providerLabel · $modelName"
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun LlmModelDialog(
    existing: LlmModel?,
    onDismiss: () -> Unit,
    onSave: (LlmModel) -> Unit,
) {
    val context = LocalContext.current
    val draftId = remember(existing) { existing?.id ?: LlmModel.newId() }
    var name by remember(existing) { mutableStateOf(existing?.name.orEmpty()) }
    var provider by remember(existing) { mutableStateOf(LatexAiProvider.ofId(existing?.provider ?: "gemini")) }
    var model by remember(existing) { mutableStateOf(existing?.model.orEmpty()) }
    var baseUrl by remember(existing) { mutableStateOf(existing?.baseUrl.orEmpty()) }
    var apiKey by remember(existing) { mutableStateOf(LatexAiKeys.get(context, draftId)) }
    var showKey by remember { mutableStateOf(false) }
    val save = {
        val cleanName = name.trim()
        if (cleanName.isNotEmpty()) {
            LatexAiKeys.put(context, draftId, apiKey)
            onSave(LlmModel(draftId, cleanName, provider.id, LlmModel.normalizeModel(provider.id, model), baseUrl.trim()))
        }
    }
    SheetDialog(
        title = stringResource(if (existing == null) R.string.llm_new_model else R.string.llm_edit_model),
        onDismiss = onDismiss,
        foot = {
            DialogButtons {
                DialogButton(stringResource(R.string.cancel), onClick = onDismiss)
                DialogButton(stringResource(R.string.save), kind = ButtonKind.CONFIRM, enabled = name.isNotBlank(), onClick = save)
            }
        },
    ) {
        Column(Modifier.padding(horizontal = 4.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            OutlinedTextField(
                value = name,
                onValueChange = { name = it },
                singleLine = true,
                label = { Text(stringResource(R.string.llm_name)) },
                placeholder = { Text(stringResource(R.string.llm_name_hint)) },
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Text, imeAction = ImeAction.Next),
                modifier = Modifier.fillMaxWidth(),
            )
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Text(stringResource(R.string.latex_ai_provider), color = LocalPalette.current.textDim.toComposeColor(), fontSize = 12.sp)
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    ProviderChip(stringResource(R.string.llm_provider_gemini), provider == LatexAiProvider.GEMINI) { provider = LatexAiProvider.GEMINI }
                    ProviderChip(stringResource(R.string.llm_provider_openai), provider == LatexAiProvider.OPENAI) { provider = LatexAiProvider.OPENAI }
                    ProviderChip(stringResource(R.string.llm_provider_claude), provider == LatexAiProvider.ANTHROPIC) { provider = LatexAiProvider.ANTHROPIC }
                    ProviderChip(stringResource(R.string.latex_ai_custom), provider == LatexAiProvider.CUSTOM) { provider = LatexAiProvider.CUSTOM }
                }
            }
            OutlinedTextField(
                value = model,
                onValueChange = { model = it },
                singleLine = true,
                placeholder = { Text(LatexAiConfig.defaultModel(provider)) },
                label = { Text(stringResource(R.string.latex_ai_model)) },
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Text, imeAction = ImeAction.Next),
                modifier = Modifier.fillMaxWidth(),
            )
            if (provider == LatexAiProvider.OPENAI || provider == LatexAiProvider.CUSTOM) {
                OutlinedTextField(
                    value = baseUrl,
                    onValueChange = { baseUrl = it },
                    singleLine = true,
                    placeholder = { Text(LatexAiConfig.defaultBaseUrl(provider)) },
                    label = { Text(stringResource(R.string.latex_ai_base_url)) },
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Uri, imeAction = ImeAction.Next),
                    modifier = Modifier.fillMaxWidth(),
                )
            }
            OutlinedTextField(
                value = apiKey,
                onValueChange = { apiKey = it },
                singleLine = true,
                label = { Text(stringResource(R.string.latex_ai_api_key)) },
                visualTransformation = if (showKey) VisualTransformation.None else PasswordVisualTransformation(),
                trailingIcon = {
                    TextButton(onClick = { showKey = !showKey }) {
                        Text(stringResource(if (showKey) R.string.latex_ai_hide_key else R.string.latex_ai_show_key))
                    }
                },
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password, imeAction = ImeAction.Done),
                modifier = Modifier.fillMaxWidth(),
            )
        }
    }
}

@Composable
private fun ProviderChip(label: String, selectedProvider: Boolean, onClick: () -> Unit) {
    val palette = LocalPalette.current
    val shape = MaterialTheme.shapes.small
    Box(
        Modifier
            .clip(shape)
            .background(if (selectedProvider) palette.selectionBackground.toComposeColor() else panelColors().raised)
            .border(1.dp, if (selectedProvider) palette.accent.toComposeColor() else palette.border.toComposeColor(), shape)
            .semantics { selected = selectedProvider }
            .clickable(onClick = onClick)
            .padding(horizontal = 12.dp, vertical = 7.dp),
    ) {
        Text(
            label,
            color = if (selectedProvider) palette.selectionForeground.toComposeColor() else palette.text.toComposeColor(),
            fontSize = 14.sp,
            maxLines = 1,
        )
    }
}
