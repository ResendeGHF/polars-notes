package com.xnotes.core.chat

import com.xnotes.core.model.NoteLinkItem
import com.xnotes.core.text.LlmText

enum class LlmChatRole { USER, ASSISTANT }

/** One immutable chat turn. [modelName] is shown for assistant replies; not sent back as content. */
data class LlmChatMessage(
    val role: LlmChatRole,
    val text: String,
    val modelName: String = "",
)

/**
 * Pure, bounded helpers for the in-app LLM chatbot: page-spec parsing and prompt construction.
 * Every user/model string is length-capped before joining so a huge note or history cannot turn
 * into an unbounded request or UI allocation.
 */
object LlmChat {
    const val MAX_CURRENT_PROMPT_CHARS = 8_000
    const val MAX_HISTORY_CHARS = 24_000
    const val MAX_MESSAGE_CHARS = 8_000
    const val MAX_PAGES = 10_000
    /** More selected pages than this are sent as one PDF instead of individual images. */
    const val PDF_PAGE_THRESHOLD = 5

    /** Parse the user's 1-based page field ("1-10", "1, 3, 5", empty = none) into valid 0-based pages. */
    fun resolvePages(spec: String, pageCount: Int): List<Int> =
        NoteLinkItem.parsePages(spec).take(MAX_PAGES).filter { it in 0 until pageCount }

    /** Whether [pageCount] selected pages should be combined into one PDF attachment. */
    fun attachmentsAsPdf(pageCount: Int): Boolean = pageCount > PDF_PAGE_THRESHOLD

    /** Default page field text for opening the chat on [currentPage] (1-based), or "" for none. */
    fun defaultPageSpec(currentPage: Int): String = if (currentPage <= 0) "" else currentPage.toString()

    /** Compact 1-based page label for UI hints, e.g. "2 pages: 1-2". */
    fun describePages(indices: List<Int>): String = NoteLinkItem.specFor(indices)

    /** Build one bounded prompt from the recent chat window and the current [prompt]. */
    fun buildPrompt(
        history: List<LlmChatMessage>,
        prompt: String,
        window: Int,
        rollingSummary: Boolean,
        trimFormatting: Boolean,
    ): String {
        val limit = window.coerceIn(2, 20)
        val cleanPrompt = prompt.take(MAX_CURRENT_PROMPT_CHARS).trim()
        val recent = history.takeLast(limit)
        val older = if (history.size > recent.size) history.dropLast(recent.size) else emptyList()
        fun clean(text: String): String {
            val bounded = text.take(MAX_MESSAGE_CHARS)
            return if (trimFormatting) LlmText.trimFormatting(bounded) else bounded
        }
        val out = StringBuilder(512)
        out.append("You are a helpful assistant inside a handwriting note app. ")
        out.append("Answer clearly in Markdown. Write mathematics in LaTeX using \$...\$ inline and \\[...\\] display equations. ")
        out.append("The attached page image(s) or PDF come from the note the user is viewing. ")
        out.append("If no pages are attached, say that no page was sent and answer from the conversation or prompt.\n")
        if (rollingSummary && older.isNotEmpty()) {
            val summary = buildString {
                var used = 0
                for (msg in older.takeLast(8)) {
                    val piece = clean(msg.text).take(400)
                    if (used + piece.length > 2400) break
                    if (isNotEmpty()) append(" ")
                    append(if (msg.role == LlmChatRole.USER) "User: " else "Assistant: ")
                    append(piece)
                    used += piece.length + 10
                }
            }
            if (summary.isNotEmpty()) {
                out.append("\nEarlier conversation summary:\n").append(summary).append('\n')
            }
        }
        if (recent.isNotEmpty()) {
            out.append("\nConversation so far:\n")
            var used = 0
            for (msg in recent) {
                val text = clean(msg.text)
                if (out.length + text.length > MAX_HISTORY_CHARS) break
                out.append(if (msg.role == LlmChatRole.USER) "User: " else "Assistant: ")
                    .append(text).append('\n')
                used += text.length
            }
        }
        out.append("\nUser: ").append(cleanPrompt)
        return out.toString().take(MAX_HISTORY_CHARS + MAX_CURRENT_PROMPT_CHARS + 4096)
    }
}
