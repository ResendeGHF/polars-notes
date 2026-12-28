package com.xnotes.ui

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.graphics.Bitmap
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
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
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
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
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.graphics.vector.ImageVector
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
import com.xnotes.core.chat.LlmChatSegment
import com.xnotes.core.model.Rgba
import com.xnotes.platform.AndroidText
import com.xnotes.platform.MathRendering
import com.xnotes.platform.ReaderHtml
import com.xnotes.settings.LlmModel
import com.xnotes.settings.Preferences
import com.xnotes.ui.icons.XnotesIcons
import com.xnotes.ui.theme.LocalPalette
import com.xnotes.ui.theme.toComposeColor
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.cancelChildren
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** One named conversation in the floating AI chat pane. Held in the active app session only. */
@Stable
internal class LlmChatConversation(
    val id: Long,
    initialName: String,
    pageSpec: String,
) {
    var name by mutableStateOf(initialName)
    /** Bumped on every name change so a slower AI naming reply never overwrites a newer title. */
    var nameEpoch = 0
    /** True until the first prompt, a manual rename or an AI-generated title replaces the temporary name. */
    var autoNamed by mutableStateOf(true)
    val messages = mutableStateListOf<LlmChatMessage>()
    var rollingSummary by mutableStateOf("")
    var summarizedUpTo by mutableStateOf(0)
    var pageSpec by mutableStateOf(pageSpec)
    var prompt by mutableStateOf("")
    var busy by mutableStateOf(false)
    var naming by mutableStateOf(false)
    var error by mutableStateOf<String?>(null)
}

/**
 * The pane's list of named chats for one tab/document. In-memory for the active session, like the
 * messages. Each book owns a long-lived scope so an in-flight reply or AI naming request keeps
 * running when the pane leaves composition on a tab switch; [close] cancels it when the tab or
 * the app goes away.
 */
@Stable
internal class LlmChatBook {
    private var nextId = 1L
    val chats = mutableStateListOf<LlmChatConversation>()
    private var scopeRef: CoroutineScope? = null
    private var closed = false

    private fun scope(): CoroutineScope? {
        if (closed) return null
        scopeRef?.let { return it }
        return CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate).also { scopeRef = it }
    }

    /** Run a chat request in this book's scope, independent of the panel's composition. */
    fun launch(block: suspend CoroutineScope.() -> Unit): Boolean {
        val scope = scope() ?: return false
        scope.launch(block = block)
        return true
    }

    /** Stop in-flight work for this tab while keeping its conversation history. */
    fun cancelActive() {
        scopeRef?.coroutineContext?.get(Job)?.cancelChildren()
        for (chat in chats) {
            chat.busy = false
            chat.naming = false
        }
    }

    /** Cancel in-flight work and discard the book when its tab or the app is closed. */
    fun close() {
        closed = true
        scopeRef?.cancel()
        scopeRef = null
        clear()
    }

    fun clear() {
        chats.clear()
        nextId = 1L
    }

    fun create(baseName: String, pageSpec: String): LlmChatConversation {
        val chat = LlmChatConversation(
            nextId++,
            LlmChat.uniqueChatName(baseName, chats.map { it.name }),
            pageSpec,
        )
        chats.add(chat)
        return chat
    }

    fun rename(chat: LlmChatConversation, rawName: String) {
        val clean = LlmChat.cleanChatName(rawName)
        if (clean.isEmpty()) return
        chat.name = LlmChat.uniqueChatName(clean, chats.filter { it !== chat }.map { it.name })
        chat.nameEpoch++
        chat.autoNamed = false
    }

    /** First sent prompt gives an automatic local name only while the chat still has its temporary one. */
    fun setAutoNameFromPrompt(chat: LlmChatConversation, prompt: String) {
        if (!chat.autoNamed) return
        LlmChat.titleFromPrompt(prompt)?.let { title ->
            chat.name = LlmChat.uniqueChatName(title, chats.filter { it !== chat }.map { it.name })
            chat.nameEpoch++
        }
        chat.autoNamed = false
    }

    fun setGeneratedName(chat: LlmChatConversation, rawName: String) {
        val clean = LlmChat.cleanChatName(rawName)
        if (clean.isEmpty()) return
        chat.name = LlmChat.uniqueChatName(clean, chats.filter { it !== chat }.map { it.name })
        chat.nameEpoch++
        chat.autoNamed = false
    }

    fun delete(chat: LlmChatConversation): Boolean {
        val index = chats.indexOf(chat)
        if (index < 0) return false
        chats.removeAt(index)
        return true
    }
}

private fun defaultChatPageSpec(editor: Editor): String =
    if (editor.canvasOpen) "" else LlmChat.defaultPageSpec(editor.pageIndex + 1)

private fun autoChatName(context: Context, editor: Editor, number: Int): String {
    val note = editor.llmChatNoteTitle().trim().ifBlank { context.getString(R.string.llm_chat_title) }
    return context.getString(R.string.llm_chat_auto_name, number, note)
}

/**
 * The floating LLM chat pane's content. It opens on the current note/canvas's chat list; choosing
 * a chat or starting a new one opens the conversation. Each chat keeps its own messages, page
 * selection, draft, rolling summary and error. Messages are held only in the active app session.
 */
@Composable
internal fun LlmChatPanel(
    editor: Editor,
    book: LlmChatBook,
    modifier: Modifier = Modifier,
    headerDragModifier: Modifier = Modifier,
    onClose: () -> Unit = { editor.chatOpen = false },
) {
    val context = LocalContext.current
    var openChatId by remember(book) { mutableStateOf(0L) }
    BackHandler {
        if (openChatId != 0L && book.chats.any { it.id == openChatId }) {
            openChatId = 0L
        } else {
            onClose()
        }
    }
    val prefs = remember(editor.prefsVersion) { editor.preferences }
    val models = prefs.llmModels
    val defaultModelId = remember(models, prefs.llmReasoningDefaultId) {
        val wanted = prefs.llmReasoningDefaultId
        if (models.any { it.id == wanted }) wanted else models.firstOrNull()?.id.orEmpty()
    }
    // Defaults once, when the pane opens; the user can change it freely afterwards.
    var modelId by remember { mutableStateOf(defaultModelId) }
    val selectedModel = models.firstOrNull { it.id == modelId }
        ?: models.firstOrNull { it.id == defaultModelId }
        ?: models.firstOrNull()

    fun newChat(): LlmChatConversation {
        val next = book.create(
            autoChatName(context, editor, book.chats.size + 1),
            defaultChatPageSpec(editor),
        )
        openChatId = next.id
        return next
    }

    // The tutorial spotlights the model picker and prompt, so open a conversation while it runs.
    LaunchedEffect(editor.tutorialOpen, editor.tutorialStep, book) {
        if (editor.tutorialOpen && editor.tutorialStep.isChat) {
            val target = book.chats.firstOrNull() ?: newChat()
            openChatId = target.id
        }
    }

    val openChat = if (openChatId != 0L) book.chats.firstOrNull { it.id == openChatId } else null
    if (openChat == null) {
        ChatListScreen(
            editor = editor,
            book = book,
            modifier = modifier,
            headerDragModifier = headerDragModifier,
            onClose = onClose,
            onOpen = { openChatId = it.id },
            onNew = { newChat() },
        )
    } else {
        ChatConversationScreen(
            editor = editor,
            book = book,
            chat = openChat,
            prefs = prefs,
            models = models,
            selectedModel = selectedModel,
            onSelectModel = { modelId = it },
            modifier = modifier,
            headerDragModifier = headerDragModifier,
            onBack = { openChatId = 0L },
            onNew = { newChat() },
            onDeleted = { openChatId = 0L },
            onClose = onClose,
        )
    }
    DisposableEffect(Unit) {
        onDispose { VlmPolicyBroker.cancelPending() }
    }
    VlmApprovalDialog()
}

@Composable
private fun ChatListScreen(
    editor: Editor,
    book: LlmChatBook,
    modifier: Modifier = Modifier,
    headerDragModifier: Modifier = Modifier,
    onClose: () -> Unit,
    onOpen: (LlmChatConversation) -> Unit,
    onNew: () -> Unit,
) {
    val palette = LocalPalette.current
    val newShape = MaterialTheme.shapes.medium
    Column(modifier.fillMaxSize()) {
        ChatHeader(
            title = stringResource(R.string.llm_chat_title),
            subtitle = stringResource(R.string.llm_chat_list_subtitle),
            dragModifier = headerDragModifier,
            onClose = onClose,
            leadingIcon = XnotesIcons.chat,
            leadingTint = palette.accent.toComposeColor(),
        )
        HorizontalDivider(color = palette.border.toComposeColor())
        val newLabel = stringResource(R.string.llm_chat_new)
        Row(
            Modifier
                .fillMaxWidth()
                .padding(horizontal = 12.dp, vertical = 10.dp)
                .clip(newShape)
                .background(palette.accent.toComposeColor())
                .clickable(role = Role.Button, onClick = onNew)
                .padding(horizontal = 12.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Icon(
                XnotesIcons.plus,
                null,
                tint = palette.onAccent.toComposeColor(),
                modifier = Modifier.size(18.dp),
            )
            Text(
                newLabel,
                color = palette.onAccent.toComposeColor(),
                fontSize = 14.sp,
                fontWeight = FontWeight.Medium,
            )
        }
        if (book.chats.isEmpty()) {
            Column(
                Modifier.fillMaxWidth().weight(1f).padding(28.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.Center,
            ) {
                Box(
                    Modifier.size(48.dp).clip(CircleShape).background(palette.surface.toComposeColor()),
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(
                        XnotesIcons.chat,
                        null,
                        tint = palette.textDim.toComposeColor(),
                        modifier = Modifier.size(24.dp),
                    )
                }
                Spacer(Modifier.height(12.dp))
                Text(
                    stringResource(R.string.llm_chat_list_empty_title),
                    color = palette.text.toComposeColor(),
                    fontSize = 15.sp,
                    fontWeight = FontWeight.Medium,
                )
                Spacer(Modifier.height(4.dp))
                Text(
                    stringResource(R.string.llm_chat_list_empty_body),
                    color = palette.textDim.toComposeColor(),
                    fontSize = 13.sp,
                    lineHeight = 18.sp,
                    textAlign = TextAlign.Center,
                )
            }
        } else {
            LazyColumn(
                modifier = Modifier.fillMaxWidth().weight(1f),
                contentPadding = PaddingValues(start = 12.dp, end = 12.dp, top = 2.dp, bottom = 12.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                val ordered = book.chats.asReversed()
                itemsIndexed(ordered, key = { _, chat -> chat.id }) { _, chat ->
                    ChatListRow(chat, onClick = { onOpen(chat) })
                }
            }
        }
    }
}

@Composable
private fun ChatListRow(chat: LlmChatConversation, onClick: () -> Unit) {
    val palette = LocalPalette.current
    val shape = MaterialTheme.shapes.medium
    val subtitle = when {
        chat.busy -> stringResource(R.string.llm_chat_sending)
        chat.naming -> stringResource(R.string.llm_chat_name_generating)
        chat.messages.isEmpty() -> stringResource(R.string.llm_chat_no_messages)
        else -> chat.messages.lastOrNull()?.text
            ?.lineSequence()
            ?.map { it.trim() }
            ?.filter { it.isNotEmpty() }
            ?.joinToString(" ")
            .orEmpty()
            .ifBlank { stringResource(R.string.llm_chat_no_messages) }
    }
    Row(
        Modifier
            .fillMaxWidth()
            .clip(shape)
            .background(palette.surface.toComposeColor())
            .border(1.dp, palette.border.toComposeColor(), shape)
            .clickable(role = Role.Button, onClick = onClick)
            .padding(horizontal = 12.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Box(
            Modifier.size(34.dp).clip(CircleShape).background(palette.accent.toComposeColor().copy(alpha = 0.12f)),
            contentAlignment = Alignment.Center,
        ) {
            if (chat.busy || chat.naming) {
                CircularProgressIndicator(
                    modifier = Modifier.size(16.dp),
                    strokeWidth = 2.dp,
                    color = palette.accent.toComposeColor(),
                )
            } else {
                Icon(
                    XnotesIcons.chat,
                    null,
                    tint = palette.accent.toComposeColor(),
                    modifier = Modifier.size(17.dp),
                )
            }
        }
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(
                chat.name,
                color = palette.text.toComposeColor(),
                fontSize = 14.sp,
                fontWeight = FontWeight.Medium,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Text(
                subtitle,
                color = palette.textDim.toComposeColor(),
                fontSize = 12.sp,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
        Icon(
            XnotesIcons.chevronRight,
            null,
            tint = palette.textDim.toComposeColor(),
            modifier = Modifier.size(18.dp),
        )
    }
}

@Composable
internal fun ChatHeader(
    title: String,
    subtitle: String?,
    dragModifier: Modifier,
    onClose: () -> Unit,
    leadingIcon: ImageVector? = null,
    leadingTint: Color = Color.Unspecified,
    onBack: (() -> Unit)? = null,
    closeLabelRes: Int = R.string.llm_chat_close,
) {
    val palette = LocalPalette.current
    Row(
        Modifier.fillMaxWidth().height(56.dp).padding(start = 4.dp, end = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (onBack != null) {
            val backLabel = stringResource(R.string.llm_chat_back)
            Tooltip(backLabel) {
                IconButton(onClick = onBack, modifier = Modifier.size(40.dp)) {
                    Icon(
                        XnotesIcons.prev,
                        backLabel,
                        tint = palette.textDim.toComposeColor(),
                        modifier = Modifier.size(18.dp),
                    )
                }
            }
        } else if (leadingIcon != null) {
            Icon(
                leadingIcon,
                null,
                tint = leadingTint,
                modifier = Modifier.padding(start = 8.dp, end = 4.dp).size(18.dp),
            )
        }
        Row(
            Modifier.weight(1f).then(dragModifier).padding(horizontal = 4.dp, vertical = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Icon(
                XnotesIcons.grip,
                null,
                tint = palette.textDim.toComposeColor().copy(alpha = 0.65f),
                modifier = Modifier.size(14.dp),
            )
            Spacer(Modifier.width(8.dp))
            Column(Modifier.weight(1f)) {
                Text(
                    title,
                    color = palette.text.toComposeColor(),
                    fontSize = 15.sp,
                    fontWeight = FontWeight.Medium,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                if (subtitle != null) {
                    Text(
                        subtitle,
                        color = palette.textDim.toComposeColor(),
                        fontSize = 11.sp,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
        }
        val closeLabel = stringResource(closeLabelRes)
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
}

@Composable
internal fun ChatActionIcon(
    icon: ImageVector,
    label: String,
    onClick: () -> Unit,
    enabled: Boolean = true,
    tint: Color? = null,
) {
    val palette = LocalPalette.current
    IconButton(
        onClick = onClick,
        enabled = enabled,
        modifier = Modifier.size(40.dp),
    ) {
        Icon(
            icon,
            label,
            tint = tint ?: palette.textDim.toComposeColor(),
            modifier = Modifier.size(18.dp),
        )
    }
}

@Composable
private fun ChatConversationScreen(
    editor: Editor,
    book: LlmChatBook,
    chat: LlmChatConversation,
    prefs: Preferences,
    models: List<LlmModel>,
    selectedModel: LlmModel?,
    onSelectModel: (String) -> Unit,
    modifier: Modifier = Modifier,
    headerDragModifier: Modifier = Modifier,
    onBack: () -> Unit,
    onNew: () -> Unit,
    onDeleted: () -> Unit,
    onClose: () -> Unit,
) {
    val palette = LocalPalette.current
    val context = LocalContext.current
    var pageFocused by remember { mutableStateOf(false) }
    var promptFocused by remember { mutableStateOf(false) }
    var renaming by remember { mutableStateOf(false) }
    var renameText by remember { mutableStateOf("") }
    var deleting by remember { mutableStateOf(false) }
    LaunchedEffect(pageFocused, promptFocused) {
        editor.panelFieldFocused = pageFocused || promptFocused
    }
    DisposableEffect(editor) {
        onDispose { editor.panelFieldFocused = false }
    }
    LaunchedEffect(chat.id) {
        renaming = false
        deleting = false
    }
    val resolvedPages = if (editor.canvasOpen) emptyList() else LlmChat.resolvePages(chat.pageSpec, editor.pageCount)
    val listState = rememberLazyListState()
    val labels = remember(context) {
        ReaderHtml.Labels(empty = context.getString(R.string.reader_empty))
    }

    fun send() {
        val text = chat.prompt.trim()
        val model = selectedModel
        if (text.isEmpty() || chat.busy) return
        val blocker = editor.chatModelBlocker(model)
        if (blocker != null) {
            chat.error = blocker
            return
        }
        if (model == null) return
        val history = chat.messages.toList()
        val activeSelection = if (prefs.llmSendActiveSelection) editor.llmActiveSelectionText() else null
        // Capture the tab's document before leaving the main thread: the reply must keep using it
        // even if the user switches tabs while the request is running in the background.
        val source = editor.captureLlmChatSource(activeSelection)
        val pages = if (source.canvas) emptyList() else LlmChat.resolvePages(chat.pageSpec, source.pageCount)
        val label = LlmChat.attachmentLabel(pages)
        val modelName = model.name.ifBlank { context.getString(R.string.llm_chat_assistant) }
        chat.error = null
        chat.busy = true
        chat.prompt = ""
        val firstMessage = chat.messages.isEmpty()
        chat.messages.add(LlmChatMessage(LlmChatRole.USER, text, attachmentLabel = label))
        if (firstMessage) book.setAutoNameFromPrompt(chat, text)
        val launched = book.launch {
            try {
                val result = try {
                    Result.success(run {
                        // Fold turns that fell out of the verbatim window into a cheap-model summary first.
                        val window = prefs.llmChatWindow.coerceIn(2, 20)
                        val olderCount = if (prefs.llmRollingSummary) (history.size - window).coerceAtLeast(0) else 0
                        var summary = chat.rollingSummary
                        if (prefs.llmRollingSummary && olderCount > chat.summarizedUpTo) {
                            val from = chat.summarizedUpTo.coerceIn(0, history.size)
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
                                chat.rollingSummary = summary
                            }
                            chat.summarizedUpTo = olderCount
                        }
                        withContext(Dispatchers.IO) {
                            editor.generateLlmChatReply(
                                source = source,
                                prompt = text,
                                history = history,
                                summary = if (prefs.llmRollingSummary) summary else "",
                                activeSelection = activeSelection,
                                model = model,
                                pageIndices = pages,
                            )
                        }
                    })
                } catch (cancelled: CancellationException) {
                    throw cancelled
                } catch (failure: Throwable) {
                    Result.failure(failure)
                }
                chat.busy = false
                result.onSuccess { reply ->
                    if (reply.isBlank()) {
                        chat.error = context.getString(R.string.llm_chat_empty_reply)
                    } else {
                        chat.messages.add(LlmChatMessage(LlmChatRole.ASSISTANT, reply, modelName))
                    }
                }.onFailure { failure ->
                    chat.error = failure.message?.takeIf { it.isNotBlank() }
                        ?: context.getString(R.string.llm_chat_error)
                }
            } finally {
                editor.releaseLlmChatSource(source)
            }
        }
        if (!launched) {
            chat.busy = false
            editor.releaseLlmChatSource(source)
        }
    }

    fun generateName() {
        if (chat.naming) return
        chat.error = null
        chat.naming = true
        val history = chat.messages.toList()
        val currentName = chat.name
        val epoch = chat.nameEpoch
        val noteTitle = editor.llmChatNoteTitle()
        val selected = selectedModel
        book.launch {
            val result = try {
                Result.success(
                    withContext(Dispatchers.IO) {
                        editor.generateLlmChatName(history, currentName, noteTitle, selected)
                    },
                )
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (failure: Throwable) {
                Result.failure(failure)
            }
            chat.naming = false
            result.onSuccess { generated ->
                if (chat.nameEpoch == epoch) book.setGeneratedName(chat, generated)
            }.onFailure { failure ->
                chat.error = failure.message?.takeIf { it.isNotBlank() }
                    ?: context.getString(R.string.llm_chat_name_error)
            }
        }
    }

    LaunchedEffect(chat.id, chat.messages.size, chat.busy, chat.error) {
        val last = chat.messages.lastIndex + (if (chat.busy) 1 else 0) + (if (chat.error != null) 1 else 0)
        if (chat.messages.isNotEmpty() && last >= 0) runCatching { listState.animateScrollToItem(last) }
    }

    if (renaming) {
        AlertDialog(
            onDismissRequest = { renaming = false },
            title = { Text(stringResource(R.string.llm_chat_rename)) },
            text = {
                OutlinedTextField(
                    value = renameText,
                    onValueChange = { renameText = it.take(LlmChat.MAX_CHAT_NAME_CHARS) },
                    singleLine = true,
                    label = { Text(stringResource(R.string.llm_chat_name_hint)) },
                )
            },
            confirmButton = {
                TextButton(
                    enabled = LlmChat.cleanChatName(renameText).isNotBlank(),
                    onClick = {
                        book.rename(chat, renameText)
                        renaming = false
                    },
                ) { Text(stringResource(R.string.rename)) }
            },
            dismissButton = {
                TextButton(onClick = { renaming = false }) { Text(stringResource(R.string.cancel)) }
            },
        )
    }
    if (deleting) {
        AlertDialog(
            onDismissRequest = { deleting = false },
            title = { Text(stringResource(R.string.llm_chat_delete_title)) },
            text = { Text(stringResource(R.string.llm_chat_delete_message, chat.name)) },
            confirmButton = {
                TextButton(
                    onClick = {
                        book.delete(chat)
                        deleting = false
                        onDeleted()
                    },
                ) { Text(stringResource(R.string.delete)) }
            },
            dismissButton = {
                TextButton(onClick = { deleting = false }) { Text(stringResource(R.string.cancel)) }
            },
        )
    }

    Column(modifier.fillMaxSize()) {
        ChatHeader(
            title = chat.name,
            subtitle = null,
            dragModifier = headerDragModifier,
            onClose = onClose,
            onBack = onBack,
        )
        HorizontalDivider(color = palette.border.toComposeColor())
        Row(
            Modifier.fillMaxWidth().padding(horizontal = 8.dp, vertical = 2.dp)
                .tutorialAnchor(TutorialAnchor.CHAT_ACTIONS),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(2.dp),
        ) {
            Spacer(Modifier.weight(1f))
            val newLabel = stringResource(R.string.llm_chat_new)
            Tooltip(newLabel) {
                ChatActionIcon(XnotesIcons.plus, newLabel, onClick = onNew)
            }
            val renameLabel = stringResource(R.string.llm_chat_rename)
            Tooltip(renameLabel) {
                ChatActionIcon(
                    XnotesIcons.edit,
                    renameLabel,
                    onClick = { renameText = chat.name; renaming = true },
                )
            }
            val aiNameLabel = stringResource(if (chat.naming) R.string.llm_chat_name_generating else R.string.llm_chat_generate_name)
            Tooltip(aiNameLabel) {
                if (chat.naming) {
                    Box(Modifier.size(40.dp), contentAlignment = Alignment.Center) {
                        CircularProgressIndicator(
                            modifier = Modifier.size(16.dp),
                            strokeWidth = 2.dp,
                            color = palette.accent.toComposeColor(),
                        )
                    }
                } else {
                    ChatActionIcon(
                        XnotesIcons.magicWand,
                        aiNameLabel,
                        onClick = { generateName() },
                        enabled = !chat.naming,
                        tint = palette.accent.toComposeColor(),
                    )
                }
            }
            val deleteLabel = stringResource(R.string.llm_chat_delete)
            Tooltip(deleteLabel) {
                ChatActionIcon(XnotesIcons.trash, deleteLabel, onClick = { deleting = true })
            }
        }
        HorizontalDivider(color = palette.border.toComposeColor())
        Row(
            Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 8.dp).tutorialAnchor(TutorialAnchor.CHAT_MODEL),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Text(
                stringResource(R.string.llm_chat_model),
                color = palette.textDim.toComposeColor(),
                fontSize = 12.sp,
            )
            Box(Modifier.weight(1f)) {
                ChatModelPicker(models = models, selected = selectedModel, onSelect = onSelectModel)
            }
        }
        HorizontalDivider(color = palette.border.toComposeColor())

        Box(Modifier.fillMaxWidth().weight(1f)) {
            if (chat.messages.isEmpty() && !chat.busy && chat.error == null) {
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
                    itemsIndexed(chat.messages, key = { index, _ -> "${chat.id}:$index" }) { _, message ->
                        ChatMessageCard(message, labels)
                    }
                    if (chat.busy) {
                        item(key = "busy-${chat.id}") {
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
                    chat.error?.let { message ->
                        item(key = "error-${chat.id}") { ChatErrorCard(message) }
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
                value = chat.pageSpec,
                onValueChange = { chat.pageSpec = it.take(80) },
                singleLine = true,
                enabled = !editor.canvasOpen,
                label = { Text(stringResource(R.string.llm_chat_pages), fontSize = 12.sp) },
                placeholder = { Text(stringResource(R.string.llm_chat_pages_placeholder), fontSize = 12.sp) },
                textStyle = TextStyle(fontSize = 13.sp, color = palette.text.toComposeColor()),
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Text, imeAction = ImeAction.Next),
                modifier = Modifier.fillMaxWidth().onFocusChanged { pageFocused = it.isFocused }
                    .tutorialAnchor(TutorialAnchor.CHAT_PAGES),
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
                    value = chat.prompt,
                    onValueChange = { chat.prompt = it.take(LlmChat.MAX_CURRENT_PROMPT_CHARS) },
                    modifier = Modifier.weight(1f).onFocusChanged { promptFocused = it.isFocused }.tutorialAnchor(TutorialAnchor.CHAT_PROMPT),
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
                Spacer(Modifier.width(2.dp))
                DictationMicButton(
                    onText = { dictated ->
                        val add = com.xnotes.core.speech.WhisperText.dictatedText(chat.prompt, "", dictated)
                        chat.prompt = (chat.prompt + add).take(LlmChat.MAX_CURRENT_PROMPT_CHARS)
                    },
                )
                Spacer(Modifier.width(2.dp))
                val sendLabel = stringResource(R.string.llm_chat_send)
                val canSend = !chat.busy && chat.prompt.isNotBlank() && selectedModel != null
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
                        if (chat.busy) {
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
internal fun ChatMarkdown(
    text: String,
    colors: ReaderHtml.Colors,
    background: Color,
    textColor: Color,
    labels: ReaderHtml.Labels,
    modifier: Modifier = Modifier,
) {
    val segments = remember(text) { LlmChat.splitCodeBlocks(text) }
    Column(modifier, verticalArrangement = Arrangement.spacedBy(8.dp)) {
        for (segment in segments) {
            when (segment) {
                is LlmChatSegment.Prose -> ChatMarkdownProse(
                    segment.markdown, colors, background, textColor, labels, Modifier.fillMaxWidth(),
                )
                is LlmChatSegment.Code -> ChatCodeBlock(segment.language, segment.code)
            }
        }
    }
}

@Composable
private fun ChatMarkdownProse(
    text: String,
    colors: ReaderHtml.Colors,
    background: Color,
    textColor: Color,
    labels: ReaderHtml.Labels,
    modifier: Modifier = Modifier,
) {
    val density = LocalDensity.current.density
    BoxWithConstraints(modifier) {
        val widthCss = if (maxWidth.value.isFinite() && maxWidth.value > 0f) maxWidth.value.toDouble() else 320.0
        val math = remember(density, widthCss) {
            ReaderHtml.MathTypeset { latex, display -> chatMath(latex, display, density, widthCss) }
        }
        var page by remember(text, colors, labels) { mutableStateOf<String?>(null) }
        LaunchedEffect(text, colors, labels, density, widthCss) {
            page = withContext(Dispatchers.Default) {
                val body = ReaderHtml.markdown(text, labels, math)
                ReaderHtml.chat(body, colors)
            }
        }
        val html = page
        if (html == null) {
            Text(
                text,
                color = textColor,
                fontSize = 15.sp,
                lineHeight = 22.sp,
                modifier = Modifier.fillMaxWidth(),
            )
        } else {
            ChatMarkdownWebView(html, background, Modifier.fillMaxWidth())
        }
    }
}

/**
 * Typesets chat formulas so their CSS size follows [ReaderHtml.BODY_FONT_PX] on any display density,
 * and widens/scales them to fit the available bubble width instead of giant or clipped equations.
 */
private fun chatMath(latex: String, display: Boolean, density: Float, maxCssWidth: Double): String? {
    val d = density.toDouble().coerceAtLeast(0.5)
    // MathRendering measures in 150-DPI page pixels; solve for the point size whose rendered font
    // matches the WebView's CSS body size (CSS px map to device-independent pixels).
    val sizePt = ReaderHtml.BODY_FONT_PX * d / AndroidText.POINTS_TO_PX
    val (bmp, box) = MathRendering.formulaBitmap(latex, sizePt, Rgba(0, 0, 0, 255), display) ?: return null
    var width = box.width / d
    var ascent = box.ascent / d
    var descent = box.descent / d
    val cap = (maxCssWidth - 2.0).coerceAtLeast(24.0)
    if (width > cap && width > 0.0) {
        val k = cap / width
        width *= k
        ascent *= k
        descent *= k
    }
    val png = java.io.ByteArrayOutputStream().also {
        bmp.compress(Bitmap.CompressFormat.PNG, 100, it)
    }.toByteArray()
    bmp.recycle()
    return ReaderHtml.mathHtml(latex, png, width, ascent, descent, display)
}

/** A script-less WebView whose height follows its rendered Markdown so the chat list scrolls as one. */
@Composable
private fun ChatMarkdownWebView(html: String, background: Color, modifier: Modifier = Modifier) {
    // WebView reports contentHeight in CSS pixels, the same unit as Compose dp.
    val heightCss = remember { mutableIntStateOf(0) }
    val height = heightCss.intValue.coerceAtLeast(20).dp
    AndroidView(
        modifier = modifier.fillMaxWidth().height(height),
        factory = { ctx ->
            ChatHtmlView(ctx).apply {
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
                onHeightCss = { measured ->
                    if (measured > 0 && measured != heightCss.intValue) heightCss.intValue = measured
                }
                setOnTouchListener { _, _ -> true }
                webViewClient = object : WebViewClient() {
                    override fun shouldOverrideUrlLoading(view: WebView, request: WebResourceRequest): Boolean = true
                    override fun onPageFinished(view: WebView, url: String?) {
                        (view as? ChatHtmlView)?.refreshHeight()
                    }
                    override fun onPageCommitVisible(view: WebView, url: String?) {
                        (view as? ChatHtmlView)?.refreshHeight()
                    }
                }
            }
        },
        update = { wv ->
            wv.setBackgroundColor(background.toArgb())
            if (wv.tag != html) {
                wv.tag = html
                wv.loadDataWithBaseURL(null, html, "text/html", "utf-8", null)
            }
            (wv as? ChatHtmlView)?.refreshHeight()
        },
        onRelease = { wv ->
            (wv as? ChatHtmlView)?.stopHeightSync()
            wv.destroy()
        },
    )
}

/**
 * WebView height arrives asynchronously and changes again when text reflows at a new pane width.
 * Poll politely for a short window after loading/resizing instead of relying on a single callback.
 */
private class ChatHtmlView(context: Context) : WebView(context) {
    var onHeightCss: ((Int) -> Unit)? = null
    private val syncHandler = Handler(Looper.getMainLooper())
    private var syncUntil = 0L
    private var syncRound = 0
    private val syncTick = object : Runnable {
        override fun run() {
            if (!isAttachedToWindow) return
            val css = contentHeight
            if (css > 0) onHeightCss?.invoke(css)
            if (SystemClock.uptimeMillis() < syncUntil) {
                syncRound++
                syncHandler.postDelayed(this, if (syncRound < 20) 16L else 48L)
            }
        }
    }

    fun refreshHeight(durationMs: Long = 800L) {
        syncUntil = maxOf(syncUntil, SystemClock.uptimeMillis() + durationMs)
        syncRound = 0
        syncHandler.removeCallbacks(syncTick)
        syncHandler.post(syncTick)
    }

    fun stopHeightSync() {
        syncHandler.removeCallbacks(syncTick)
    }

    override fun onSizeChanged(w: Int, h: Int, oldw: Int, oldh: Int) {
        super.onSizeChanged(w, h, oldw, oldh)
        if (w > 0 && w != oldw) refreshHeight(900L)
    }

    override fun onAttachedToWindow() {
        super.onAttachedToWindow()
        refreshHeight()
    }

    override fun onDetachedFromWindow() {
        stopHeightSync()
        super.onDetachedFromWindow()
    }
}
