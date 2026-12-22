package com.xnotes.ui

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.graphics.Bitmap
import android.view.View
import android.webkit.WebResourceRequest
import android.webkit.WebView
import android.webkit.WebViewClient
import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ArrowDropDown
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshots.SnapshotStateList
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import com.xnotes.R
import com.xnotes.core.chat.LlmChat
import com.xnotes.core.chat.LlmChatMessage
import com.xnotes.core.chat.LlmChatRole
import com.xnotes.core.model.Rgba
import com.xnotes.platform.MathRendering
import com.xnotes.platform.ReaderHtml
import com.xnotes.settings.LlmModel
import com.xnotes.ui.icons.XnotesIcons
import com.xnotes.ui.theme.LocalPalette
import com.xnotes.ui.theme.toComposeColor
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * The side-by-side LLM chat panel. It sends the page(s) typed in the page field, defaulting to the
 * page in view when opened, lets the user choose one of the saved models (defaulting to the
 * Reasoning default), renders assistant Markdown and equations, and copies either side's text.
 */
@Composable
internal fun LlmChatPanel(
    editor: Editor,
    messages: SnapshotStateList<LlmChatMessage>,
    modifier: Modifier = Modifier,
    onClose: () -> Unit = { editor.chatOpen = false },
) {
    val palette = LocalPalette.current
    val context = LocalContext.current
    BackHandler(onBack = onClose)
    val prefs = remember(editor.prefsVersion) { editor.preferences }
    val models = prefs.llmModels
    val defaultModelId = remember(models, prefs.llmReasoningDefaultId) {
        val wanted = prefs.llmReasoningDefaultId
        if (models.any { it.id == wanted }) wanted else models.firstOrNull()?.id.orEmpty()
    }
    // Defaults once, when the panel opens; the user can change it freely afterwards.
    var modelId by remember { mutableStateOf(defaultModelId) }
    val selectedModel = models.firstOrNull { it.id == modelId }
        ?: models.firstOrNull { it.id == defaultModelId }
        ?: models.firstOrNull()
    var pageSpec by remember {
        mutableStateOf(if (editor.canvasOpen) "" else LlmChat.defaultPageSpec(editor.pageIndex + 1))
    }
    var prompt by remember { mutableStateOf("") }
    var busy by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }
    var rollingSummary by remember { mutableStateOf("") }
    var summarizedUpTo by remember { mutableStateOf(0) }
    var pageFocused by remember { mutableStateOf(false) }
    var promptFocused by remember { mutableStateOf(false) }
    LaunchedEffect(pageFocused, promptFocused) {
        editor.panelFieldFocused = pageFocused || promptFocused
    }
    DisposableEffect(editor) {
        onDispose { editor.panelFieldFocused = false }
    }
    val resolvedPages = if (editor.canvasOpen) emptyList() else LlmChat.resolvePages(pageSpec, editor.pageCount)
    val scope = rememberCoroutineScope()
    val listState = rememberLazyListState()
    val labels = remember(context) {
        ReaderHtml.Labels(empty = context.getString(R.string.reader_empty))
    }

    fun send() {
        val text = prompt.trim()
        val model = selectedModel
        if (text.isEmpty() || busy) return
        val blocker = editor.chatModelBlocker(model)
        if (blocker != null) {
            error = blocker
            return
        }
        if (model == null) return
        val history = messages.toList()
        val pages = resolvedPages
        val label = LlmChat.attachmentLabel(pages)
        val activeSelection = if (prefs.llmSendActiveSelection) editor.llmActiveSelectionText() else null
        val modelName = model.name.ifBlank { context.getString(R.string.llm_chat_assistant) }
        error = null
        busy = true
        prompt = ""
        messages.add(LlmChatMessage(LlmChatRole.USER, text, attachmentLabel = label))
        scope.launch {
            val result = runCatching {
                // Fold turns that fell out of the verbatim window into a cheap-model summary first.
                val window = prefs.llmChatWindow.coerceIn(2, 20)
                val olderCount = if (prefs.llmRollingSummary) (history.size - window).coerceAtLeast(0) else 0
                var summary = rollingSummary
                if (prefs.llmRollingSummary && olderCount > summarizedUpTo) {
                    val from = summarizedUpTo.coerceIn(0, history.size)
                    val to = olderCount.coerceIn(from, history.size)
                    val dropped = history.subList(from, to)
                    if (dropped.isNotEmpty()) {
                        val aiSummary = withContext(Dispatchers.IO) {
                            editor.summarizeLlmChat(summary, dropped)
                        }
                        summary = aiSummary ?: listOf(summary, LlmChat.localSummary(dropped))
                            .filter { it.isNotBlank() }
                            .joinToString(" ")
                            .take(LlmChat.MAX_SUMMARY_CHARS)
                        rollingSummary = summary
                    }
                    summarizedUpTo = olderCount
                }
                withContext(Dispatchers.IO) {
                    editor.generateLlmChatReply(
                        prompt = text,
                        history = history,
                        summary = if (prefs.llmRollingSummary) summary else "",
                        activeSelection = activeSelection,
                        model = model,
                        pageIndices = pages,
                    )
                }
            }
            busy = false
            result.onSuccess { reply ->
                if (reply.isBlank()) {
                    error = context.getString(R.string.llm_chat_empty_reply)
                } else {
                    messages.add(LlmChatMessage(LlmChatRole.ASSISTANT, reply, modelName))
                }
            }.onFailure { failure ->
                error = failure.message?.takeIf { it.isNotBlank() }
                    ?: context.getString(R.string.llm_chat_error)
            }
        }
    }

    LaunchedEffect(messages.size, busy, error) {
        val last = messages.lastIndex + (if (busy) 1 else 0) + (if (error != null) 1 else 0)
        if (messages.isNotEmpty() && last >= 0) runCatching { listState.animateScrollToItem(last) }
    }

    Column(
        modifier
            .fillMaxHeight()
            .background(palette.panel.toComposeColor()),
    ) {
        Row(
            Modifier.fillMaxWidth().height(52.dp).padding(start = 12.dp, end = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Icon(
                XnotesIcons.chat,
                null,
                tint = palette.accent.toComposeColor(),
                modifier = Modifier.size(18.dp),
            )
            Spacer(Modifier.width(8.dp))
            Text(
                stringResource(R.string.llm_chat_title),
                color = palette.text.toComposeColor(),
                fontSize = 15.sp,
                fontWeight = FontWeight.Medium,
                modifier = Modifier.weight(1f),
            )
            val closeLabel = stringResource(R.string.llm_chat_close)
            Tooltip(closeLabel) {
                IconButton(onClick = onClose, modifier = Modifier.size(40.dp)) {
                    Icon(
                        XnotesIcons.close,
                        closeLabel,
                        tint = palette.textDim.toComposeColor(),
                        modifier = Modifier.size(18.dp),
                    )
                }
            }
        }
        HorizontalDivider(color = palette.border.toComposeColor())
        Row(
            Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Text(
                stringResource(R.string.llm_chat_model),
                color = palette.textDim.toComposeColor(),
                fontSize = 12.sp,
            )
            Box(Modifier.weight(1f)) {
                ChatModelPicker(models = models, selected = selectedModel, onSelect = { modelId = it })
            }
        }
        HorizontalDivider(color = palette.border.toComposeColor())

        Box(Modifier.fillMaxWidth().weight(1f)) {
            if (messages.isEmpty() && !busy && error == null) {
                Column(
                    Modifier.fillMaxSize().padding(24.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.Center,
                ) {
                    Icon(
                        XnotesIcons.chat,
                        null,
                        tint = palette.textDim.toComposeColor(),
                        modifier = Modifier.size(28.dp),
                    )
                    Spacer(Modifier.height(10.dp))
                    Text(
                        stringResource(R.string.llm_chat_empty),
                        color = palette.textDim.toComposeColor(),
                        fontSize = 13.sp,
                        lineHeight = 18.sp,
                        textAlign = TextAlign.Center,
                    )
                }
            } else {
                LazyColumn(
                    state = listState,
                    modifier = Modifier.fillMaxSize(),
                    contentPadding = PaddingValues(12.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    itemsIndexed(messages, key = { index, _ -> index }) { _, message ->
                        ChatMessageCard(message, labels)
                    }
                    if (busy) {
                        item(key = "busy") {
                            Row(
                                Modifier.fillMaxWidth().padding(vertical = 4.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                            ) {
                                CircularProgressIndicator(
                                    modifier = Modifier.size(16.dp),
                                    strokeWidth = 2.dp,
                                    color = palette.accent.toComposeColor(),
                                )
                                Text(
                                    stringResource(R.string.llm_chat_sending),
                                    color = palette.textDim.toComposeColor(),
                                    fontSize = 12.sp,
                                )
                            }
                        }
                    }
                    error?.let { message ->
                        item(key = "error") { ChatErrorCard(message) }
                    }
                }
            }
        }

        HorizontalDivider(color = palette.border.toComposeColor())
        Column(
            Modifier.fillMaxWidth().padding(10.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            OutlinedTextField(
                value = pageSpec,
                onValueChange = { pageSpec = it.take(80) },
                singleLine = true,
                enabled = !editor.canvasOpen,
                label = { Text(stringResource(R.string.llm_chat_pages), fontSize = 12.sp) },
                placeholder = { Text(stringResource(R.string.llm_chat_pages_placeholder), fontSize = 12.sp) },
                textStyle = TextStyle(fontSize = 13.sp, color = palette.text.toComposeColor()),
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Text, imeAction = ImeAction.Next),
                modifier = Modifier.fillMaxWidth().onFocusChanged { pageFocused = it.isFocused },
            )
            val pageHint = when {
                editor.canvasOpen -> stringResource(R.string.llm_chat_canvas_no_pages)
                resolvedPages.isEmpty() -> stringResource(R.string.llm_chat_pages_empty_hint)
                LlmChat.attachmentsAsPdf(resolvedPages.size) ->
                    stringResource(R.string.llm_chat_pages_pdf_hint, LlmChat.describePages(resolvedPages))
                else -> stringResource(R.string.llm_chat_pages_hint, LlmChat.describePages(resolvedPages))
            }
            Text(
                pageHint,
                color = palette.textDim.toComposeColor(),
                fontSize = 11.sp,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.Bottom) {
                OutlinedTextField(
                    value = prompt,
                    onValueChange = { prompt = it.take(LlmChat.MAX_CURRENT_PROMPT_CHARS) },
                    modifier = Modifier.weight(1f).onFocusChanged { promptFocused = it.isFocused },
                    label = { Text(stringResource(R.string.llm_chat_prompt), fontSize = 12.sp) },
                    placeholder = { Text(stringResource(R.string.llm_chat_prompt_placeholder), fontSize = 12.sp) },
                    textStyle = TextStyle(fontSize = 14.sp, color = palette.text.toComposeColor()),
                    minLines = 1,
                    maxLines = 5,
                    keyboardOptions = KeyboardOptions(
                        capitalization = KeyboardCapitalization.Sentences,
                        imeAction = ImeAction.Send,
                    ),
                    keyboardActions = KeyboardActions(onSend = { send() }),
                )
                Spacer(Modifier.width(8.dp))
                val sendLabel = stringResource(R.string.llm_chat_send)
                val canSend = !busy && prompt.isNotBlank() && selectedModel != null
                Tooltip(sendLabel) {
                    Box(
                        Modifier
                            .size(48.dp)
                            .clip(CircleShape)
                            .background(
                                if (canSend) palette.accent.toComposeColor() else palette.surface.toComposeColor(),
                            )
                            .clickable(enabled = canSend, role = Role.Button, onClick = { send() }),
                        contentAlignment = Alignment.Center,
                    ) {
                        if (busy) {
                            CircularProgressIndicator(
                                modifier = Modifier.size(20.dp),
                                strokeWidth = 2.dp,
                                color = palette.accent.toComposeColor(),
                            )
                        } else {
                            Icon(
                                XnotesIcons.send,
                                sendLabel,
                                tint = if (canSend) palette.onAccent.toComposeColor() else palette.disabled.toComposeColor(),
                                modifier = Modifier.size(20.dp),
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun ChatModelPicker(
    models: List<LlmModel>,
    selected: LlmModel?,
    onSelect: (String) -> Unit,
) {
    val palette = LocalPalette.current
    var open by remember { mutableStateOf(false) }
    val shape = MaterialTheme.shapes.small
    Box(Modifier.fillMaxWidth()) {
        Row(
            Modifier
                .fillMaxWidth()
                .clip(shape)
                .background(palette.surface.toComposeColor())
                .border(1.dp, palette.border.toComposeColor(), shape)
                .clickable(enabled = models.isNotEmpty(), role = Role.Button) { open = true }
                .padding(horizontal = 10.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                selected?.name ?: stringResource(R.string.llm_chat_no_model),
                color = if (selected != null) palette.text.toComposeColor() else palette.textDim.toComposeColor(),
                fontSize = 13.sp,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f),
            )
            Icon(
                Icons.Filled.ArrowDropDown,
                null,
                tint = palette.textDim.toComposeColor(),
                modifier = Modifier.size(18.dp),
            )
        }
        DropdownMenu(expanded = open, onDismissRequest = { open = false }) {
            models.forEach { model ->
                DropdownMenuItem(
                    text = {
                        Column {
                            Text(
                                model.name,
                                color = palette.text.toComposeColor(),
                                fontSize = 13.sp,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                            Text(
                                llmModelSummary(model),
                                color = palette.textDim.toComposeColor(),
                                fontSize = 11.sp,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                    },
                    onClick = {
                        onSelect(model.id)
                        open = false
                    },
                )
            }
        }
    }
}

@Composable
private fun ChatMessageCard(message: LlmChatMessage, labels: ReaderHtml.Labels) {
    val palette = LocalPalette.current
    val context = LocalContext.current
    val clipboard = remember(context) {
        context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
    }
    val assistant = message.role == LlmChatRole.ASSISTANT
    val shape = MaterialTheme.shapes.medium
    val backgroundRgba = if (assistant) palette.surface else palette.surfaceHi
    val background = backgroundRgba.toComposeColor()
    val copyLabel = stringResource(
        if (assistant) R.string.llm_chat_copy_response else R.string.llm_chat_copy_prompt,
    )
    val roleLabel = if (assistant) {
        message.modelName.ifBlank { stringResource(R.string.llm_chat_assistant) }
    } else {
        stringResource(R.string.llm_chat_you)
    }
    val shownRole = if (!assistant && message.attachmentLabel.isNotBlank()) {
        "$roleLabel · ${message.attachmentLabel}"
    } else roleLabel
    val colors = remember(palette) {
        ReaderHtml.Colors(
            background = Rgba.toHex(palette.surface),
            text = Rgba.toHex(palette.text),
            muted = Rgba.toHex(palette.textDim),
            accent = Rgba.toHex(palette.accent),
            surface = Rgba.toHex(palette.surfaceHi),
            border = Rgba.toHex(palette.border),
        )
    }
    Column(
        Modifier
            .fillMaxWidth()
            .clip(shape)
            .background(background)
            .border(1.dp, palette.border.toComposeColor(), shape),
    ) {
        Row(
            Modifier.fillMaxWidth().padding(start = 12.dp, end = 4.dp, top = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                shownRole,
                color = if (assistant) palette.accent.toComposeColor() else palette.textDim.toComposeColor(),
                fontSize = 11.sp,
                fontWeight = FontWeight.Medium,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f),
            )
            Tooltip(copyLabel) {
                IconButton(
                    onClick = {
                        runCatching {
                            clipboard?.setPrimaryClip(ClipData.newPlainText(copyLabel, message.text))
                            Toast.makeText(context, context.getString(R.string.copied), Toast.LENGTH_SHORT).show()
                        }
                    },
                    modifier = Modifier.size(30.dp),
                ) {
                    Icon(
                        XnotesIcons.copy,
                        copyLabel,
                        tint = palette.textDim.toComposeColor(),
                        modifier = Modifier.size(14.dp),
                    )
                }
            }
        }
        if (assistant) {
            ChatMarkdown(
                text = message.text,
                colors = colors,
                background = background,
                textColor = palette.text.toComposeColor(),
                labels = labels,
                modifier = Modifier.fillMaxWidth().padding(start = 12.dp, end = 12.dp, bottom = 10.dp),
            )
        } else {
            SelectionContainer {
                Text(
                    message.text,
                    color = palette.text.toComposeColor(),
                    fontSize = 14.sp,
                    lineHeight = 20.sp,
                    modifier = Modifier.fillMaxWidth().padding(start = 12.dp, end = 12.dp, bottom = 10.dp),
                )
            }
        }
    }
}

@Composable
private fun ChatErrorCard(message: String) {
    val palette = LocalPalette.current
    val shape = MaterialTheme.shapes.medium
    Text(
        message,
        color = palette.danger.toComposeColor(),
        fontSize = 13.sp,
        lineHeight = 18.sp,
        modifier = Modifier
            .fillMaxWidth()
            .clip(shape)
            .background(palette.surface.toComposeColor())
            .border(1.dp, palette.danger.toComposeColor().copy(alpha = 0.5f), shape)
            .padding(12.dp),
    )
}

@Composable
private fun ChatMarkdown(
    text: String,
    colors: ReaderHtml.Colors,
    background: Color,
    textColor: Color,
    labels: ReaderHtml.Labels,
    modifier: Modifier = Modifier,
) {
    val html by produceState<String?>(null, text, colors, labels) {
        value = withContext(Dispatchers.Default) {
            val body = ReaderHtml.markdown(text, labels, ::chatMath)
            ReaderHtml.chat(body, colors)
        }
    }
    val page = html
    if (page == null) {
        Text(
            text,
            color = textColor,
            fontSize = 14.sp,
            lineHeight = 20.sp,
            modifier = modifier,
        )
    } else {
        ChatMarkdownWebView(page, background, modifier)
    }
}

/** Typesets chat formulas at the same CSS px size as [ReaderHtml.chat]'s body text. */
private fun chatMath(latex: String, display: Boolean): String? {
    val (bmp, box) = MathRendering.formulaBitmap(
        latex,
        ReaderHtml.BODY_FONT_PX,
        Rgba(0, 0, 0, 255),
        display,
    ) ?: return null
    val png = java.io.ByteArrayOutputStream().also {
        bmp.compress(Bitmap.CompressFormat.PNG, 100, it)
    }.toByteArray()
    bmp.recycle()
    return ReaderHtml.mathHtml(latex, png, box.width, box.ascent, box.descent, display)
}

/** A script-less WebView whose height follows its rendered Markdown so the chat list scrolls as one. */
@Composable
private fun ChatMarkdownWebView(html: String, background: Color, modifier: Modifier = Modifier) {
    val density = LocalDensity.current
    val heightPx = remember { mutableIntStateOf(1) }
    val height = with(density) { heightPx.intValue.coerceAtLeast(1).toDp() }
    AndroidView(
        modifier = modifier.fillMaxWidth().heightIn(min = 20.dp).height(height),
        factory = { ctx ->
            WebView(ctx).apply {
                settings.javaScriptEnabled = false
                settings.allowFileAccess = false
                settings.allowContentAccess = false
                settings.blockNetworkLoads = true
                settings.setSupportZoom(false)
                settings.builtInZoomControls = false
                settings.displayZoomControls = false
                settings.loadWithOverviewMode = false
                settings.useWideViewPort = true
                isVerticalScrollBarEnabled = false
                isHorizontalScrollBarEnabled = false
                overScrollMode = View.OVER_SCROLL_NEVER
                isFocusable = false
                isFocusableInTouchMode = false
                isLongClickable = false
                setBackgroundColor(background.toArgb())
                setOnTouchListener { _, _ -> true }
                webViewClient = object : WebViewClient() {
                    override fun shouldOverrideUrlLoading(view: WebView, request: WebResourceRequest): Boolean = true
                    override fun onPageFinished(view: WebView, url: String?) {
                        view.post { syncChatWebHeight(view, heightPx) }
                    }
                }
                addOnLayoutChangeListener { view, _, _, _, _, _, _, _, _ ->
                    view.post { (view as? WebView)?.let { syncChatWebHeight(it, heightPx) } }
                }
            }
        },
        update = { wv ->
            wv.setBackgroundColor(background.toArgb())
            if (wv.tag != html) {
                wv.tag = html
                wv.loadDataWithBaseURL(null, html, "text/html", "utf-8", null)
            }
            wv.post { syncChatWebHeight(wv, heightPx) }
        },
        onRelease = { it.destroy() },
    )
}

private fun syncChatWebHeight(view: WebView, height: androidx.compose.runtime.MutableIntState) {
    val measured = view.contentHeight
    if (measured > 0 && measured != height.intValue) height.intValue = measured
}
