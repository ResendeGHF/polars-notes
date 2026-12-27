package com.xnotes.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.xnotes.R
import com.xnotes.settings.Preferences
import com.xnotes.ui.theme.LocalPalette
import com.xnotes.ui.theme.toComposeColor
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import org.json.JSONObject
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit

/** One pending "Ask" consent for a VLM/LLM Math Studio action. */
internal class VlmApprovalRequest(
    val toolName: String,
    val pane: String,
    val title: String,
    val description: String,
    val arguments: String,
) {
    val latch = CountDownLatch(1)
    @Volatile var allowed: Boolean? = null
}

/**
 * Secure consent gate for model-invoked tools. [MathStudioCatalog] policies choose allow, deny
 * or ask; an ask blocks the model's tool thread until the user accepts or refuses the dialog.
 */
internal object VlmPolicyBroker {
    private val _pending = MutableStateFlow<VlmApprovalRequest?>(null)
    val pending: StateFlow<VlmApprovalRequest?> = _pending.asStateFlow()

    fun authorize(prefs: Preferences, spec: MathStudioToolSpec, args: JSONObject): Boolean {
        return when (MathStudioCatalog.policy(prefs, spec.name)) {
            VLM_POLICY_ALLOW -> true
            VLM_POLICY_DENY -> false
            else -> request(spec, args)
        }
    }

    fun request(spec: MathStudioToolSpec, args: JSONObject): Boolean {
        val summary = summarizeArguments(args)
        val req = VlmApprovalRequest(spec.name, spec.pane, spec.title, spec.description, summary)
        _pending.value = req
        val answered = runCatching { req.latch.await(ASK_TIMEOUT_SECONDS, TimeUnit.SECONDS) }.getOrDefault(false)
        if (_pending.value === req) _pending.value = null
        return answered && req.allowed == true
    }

    fun answer(allow: Boolean) {
        val req = _pending.value ?: return
        req.allowed = allow
        _pending.value = null
        req.latch.countDown()
    }

    fun cancelPending() {
        val req = _pending.value ?: return
        req.allowed = false
        _pending.value = null
        req.latch.countDown()
    }

    private fun summarizeArguments(args: JSONObject): String {
        if (args.length() == 0) return ""
        val text = runCatching { args.toString(2) }.getOrDefault(args.toString())
        return if (text.length > 2400) text.take(2400) + "\n…" else text
    }

    private const val ASK_TIMEOUT_SECONDS = 180L
}

/** Confirmation dialog shown for any Ask-policy model action. */
@Composable
internal fun VlmApprovalDialog() {
    val pending by VlmPolicyBroker.pending.collectAsState()
    val req = pending ?: return
    val palette = LocalPalette.current
    SheetDialog(
        title = stringResource(R.string.vlm_allow_title, req.title),
        text = stringResource(R.string.vlm_action_policy_hint),
        onDismiss = { VlmPolicyBroker.answer(false) },
        width = 440.dp,
        foot = {
            DialogButtons {
                DialogButton(stringResource(R.string.vlm_deny), onClick = { VlmPolicyBroker.answer(false) })
                DialogButton(
                    stringResource(R.string.vlm_allow),
                    kind = ButtonKind.CONFIRM,
                    onClick = { VlmPolicyBroker.answer(true) },
                )
            }
        },
    ) {
        Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                val chipShape = MaterialTheme.shapes.small
                Text(
                    req.pane,
                    color = palette.selectionForeground.toComposeColor(),
                    fontSize = 11.sp,
                    fontWeight = FontWeight.Medium,
                    modifier = Modifier.clip(chipShape)
                        .background(palette.selectionBackground.toComposeColor())
                        .padding(horizontal = 8.dp, vertical = 4.dp),
                )
                Text(req.toolName, color = palette.textDim.toComposeColor(), fontSize = 11.sp, fontFamily = FontFamily.Monospace)
            }
            Text(req.description, color = palette.text.toComposeColor(), fontSize = 13.sp, lineHeight = 18.sp)
            if (req.arguments.isNotBlank()) {
                val shape = MaterialTheme.shapes.medium
                Column(
                    Modifier.fillMaxWidth().clip(shape).background(panelColors().well)
                        .border(1.dp, palette.border.toComposeColor(), shape)
                        .padding(10.dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                    Text(
                        stringResource(R.string.vlm_arguments),
                        color = palette.textDim.toComposeColor(),
                        fontSize = 10.sp,
                        fontWeight = FontWeight.Medium,
                    )
                    Text(
                        req.arguments,
                        color = palette.text.toComposeColor(),
                        fontSize = 11.sp,
                        lineHeight = 15.sp,
                        fontFamily = FontFamily.Monospace,
                    )
                }
            }
        }
    }
}

/** The VLM policies preference page: every Math Studio API action grouped by pane. */
@Composable
internal fun vlmPolicyGroups(s: PrefsState): List<PrefGroup> {
    val p = s.prefs
    val options = listOf(
        VLM_POLICY_ALLOW to stringResource(R.string.vlm_policy_allow),
        VLM_POLICY_ASK to stringResource(R.string.vlm_policy_ask),
        VLM_POLICY_DENY to stringResource(R.string.vlm_policy_deny),
    )
    return MathStudioCatalog.panes().map { pane ->
        val specs = MathStudioCatalog.specsForPane(pane)
        PrefGroup(
            items = specs.map { spec ->
                PrefItem(spec.title, spec.description) {
                    PrefRow {
                        PrefLabel(spec.title, spec.description, modifier = Modifier.weight(1f))
                        ChoiceField(options, MathStudioCatalog.policy(p, spec.name)) { policy ->
                            s.update(p.copy(vlmToolPolicies = p.vlmToolPolicies + (spec.name to policy)))
                        }
                    }
                }
            },
            caption = pane,
        )
    } + PrefGroup(
        items = listOf(
            PrefItem(stringResource(R.string.vlm_policies_about), stringResource(R.string.vlm_policy_ask_note), searchable = false) {
                Column(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 12.dp)) {
                    Text(
                        stringResource(R.string.vlm_policy_ask_note),
                        color = LocalPalette.current.textDim.toComposeColor(),
                        fontSize = 12.sp,
                        lineHeight = 17.sp,
                    )
                }
            },
        ),
        caption = stringResource(R.string.vlm_policies_about),
    )
}
