package com.xnotes.ui

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.DialogProperties
import com.xnotes.R
import com.xnotes.settings.Preferences
import com.xnotes.ui.theme.LocalPalette
import com.xnotes.ui.theme.toComposeColor
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import org.json.JSONObject
import java.util.ArrayDeque
import java.util.concurrent.CountDownLatch

/** One pending "Ask" consent for a VLM/LLM Math Studio action. */
internal class VlmApprovalRequest(
    val toolName: String,
    val pane: String,
    val title: String,
    val description: String,
    val arguments: String,
    /** Raw code argument (usually Python), shown separately from the rest of the JSON. */
    val code: String? = null,
    val codeLanguage: String = "text",
) {
    val latch = CountDownLatch(1)
    @Volatile var allowed: Boolean? = null
}

/**
 * Secure consent gate for model-invoked tools. [MathStudioCatalog] policies choose allow, deny
 * or ask; an ask blocks the model's tool thread until the user accepts or refuses the dialog.
 */
internal object VlmPolicyBroker {
    private val lock = Any()
    private val queue = ArrayDeque<VlmApprovalRequest>()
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
        val req = buildRequest(spec, args)
        synchronized(lock) {
            queue.addLast(req)
            if (_pending.value == null) _pending.value = req
        }
        // Only an explicit Allow/Deny in the persisted on-screen dialog releases this latch.
        val answered = runCatching { req.latch.await() }.isSuccess
        return answered && req.allowed == true
    }

    internal fun buildRequest(spec: MathStudioToolSpec, args: JSONObject): VlmApprovalRequest {
        val rawCode = (args.opt("code") as? String)?.takeIf { it.isNotBlank() }
        val code = rawCode?.let { if (it.length > MAX_CODE_CHARS) it.take(MAX_CODE_CHARS) + "\n…" else it }
        val rest = if (rawCode == null) {
            args
        } else {
            JSONObject().also { copy ->
                for (key in args.keys()) if (key != "code") copy.put(key, args.get(key))
            }
        }
        val language = when {
            rawCode == null -> "text"
            spec.pane.equals("Python", ignoreCase = true) && args.optString("kind").equals("markdown", ignoreCase = true) -> "markdown"
            spec.pane.equals("Python", ignoreCase = true) -> "python"
            else -> "text"
        }
        return VlmApprovalRequest(
            spec.name, spec.pane, spec.title, spec.description, summarizeArguments(rest), code, language,
        )
    }

    fun answer(allow: Boolean) {
        val req = _pending.value ?: return
        answer(req, allow)
    }

    /** Answer [request] only while it is still the visible prompt; stale taps are ignored. */
    fun answer(request: VlmApprovalRequest, allow: Boolean) {
        synchronized(lock) {
            if (_pending.value !== request) return
            queue.remove(request)
            _pending.value = queue.peekFirst()
        }
        request.allowed = allow
        request.latch.countDown()
    }

    /** Explicit programmatic cancellation; UI lifecycle changes never auto-deny a pending prompt. */
    fun cancelPending() {
        val cancelled: List<VlmApprovalRequest>
        synchronized(lock) {
            cancelled = queue.toList()
            queue.clear()
            _pending.value = null
        }
        for (req in cancelled) {
            req.allowed = false
            req.latch.countDown()
        }
    }

    private fun summarizeArguments(args: JSONObject): String {
        if (args.length() == 0) return ""
        val text = runCatching { args.toString(2) }.getOrDefault(args.toString())
        return if (text.length > MAX_ARGUMENT_CHARS) text.take(MAX_ARGUMENT_CHARS) + "\n…" else text
    }

    private const val MAX_ARGUMENT_CHARS = 4000
    private const val MAX_CODE_CHARS = 20_000
}

/** Confirmation dialog shown for any Ask-policy model action. */
@Composable
internal fun VlmApprovalDialog() {
    val pending by VlmPolicyBroker.pending.collectAsState()
    val req = pending ?: return
    val palette = LocalPalette.current
    // Comfortably wide on tablets for code and arguments, but still inset on phones.
    val config = LocalConfiguration.current
    val dialogWidth = (config.screenWidthDp - 32).coerceIn(320, 860).dp
    // This consent gate is deliberately modal and undismissable: outside taps, Back and
    // lifecycle/pane visibility changes can never close it or count as a denial.
    BackHandler(enabled = true) { }
    SheetDialog(
        title = stringResource(R.string.vlm_allow_title, req.title),
        text = stringResource(R.string.vlm_action_policy_hint),
        onDismiss = { },
        width = dialogWidth,
        gap = 14.dp,
        properties = DialogProperties(
            usePlatformDefaultWidth = false,
            dismissOnBackPress = false,
            dismissOnClickOutside = false,
        ),
        foot = {
            DialogButtons {
                DialogButton(stringResource(R.string.vlm_deny), onClick = { VlmPolicyBroker.answer(req, false) })
                DialogButton(
                    stringResource(R.string.vlm_allow),
                    kind = ButtonKind.CONFIRM,
                    onClick = { VlmPolicyBroker.answer(req, true) },
                )
            }
        },
    ) {
        Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            BackHandler(enabled = true) { }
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
                Text(
                    req.toolName,
                    color = palette.textDim.toComposeColor(),
                    fontSize = 11.sp,
                    fontFamily = FontFamily.Monospace,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f),
                )
            }
            Text(req.description, color = palette.text.toComposeColor(), fontSize = 14.sp, lineHeight = 20.sp)
            val code = req.code
            if (!code.isNullOrBlank()) {
                Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text(
                        stringResource(R.string.vlm_code_to_run),
                        color = palette.textDim.toComposeColor(),
                        fontSize = 12.sp,
                        fontWeight = FontWeight.Medium,
                    )
                    ChatCodeBlock(
                        language = req.codeLanguage,
                        code = code,
                        modifier = Modifier.fillMaxWidth(),
                        fontSize = 13.5.sp,
                        lineHeight = 20.sp,
                    )
                }
            }
            if (req.arguments.isNotBlank()) {
                val shape = MaterialTheme.shapes.medium
                Column(
                    Modifier.fillMaxWidth().clip(shape).background(panelColors().well)
                        .border(1.dp, palette.border.toComposeColor(), shape)
                        .padding(12.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    Text(
                        stringResource(R.string.vlm_arguments),
                        color = palette.textDim.toComposeColor(),
                        fontSize = 12.sp,
                        fontWeight = FontWeight.Medium,
                    )
                    SelectionContainer {
                        Text(
                            req.arguments,
                            color = palette.text.toComposeColor(),
                            fontSize = 12.sp,
                            lineHeight = 18.sp,
                            fontFamily = FontFamily.Monospace,
                        )
                    }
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
    val firstPane = MathStudioCatalog.panes().firstOrNull()
    return MathStudioCatalog.panes().map { pane ->
        val specs = MathStudioCatalog.specsForPane(pane)
        PrefGroup(
            items = specs.map { spec ->
                val anchor = if (pane == firstPane && spec === specs.firstOrNull()) TutorialAnchor.PREFS_VLM_POLICIES else null
                PrefItem(spec.title, spec.description, anchor = anchor) {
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
