package com.xnotes.core.chat

import com.xnotes.core.model.NoteLinkItem
import com.xnotes.core.text.LlmText

enum class LlmChatRole { USER, ASSISTANT }

/** One immutable chat turn. [modelName] is shown for assistant replies; not sent back as content. */
data class LlmChatMessage(
    val role: LlmChatRole,
    val text: String,
    val modelName: String = "",
    /** Short label for page/image attachments sent with this turn, never the raw image bytes. */
    val attachmentLabel: String = "",
)

/** Optimisation context assembled for one chatbot request, all bounded before entering the prompt. */
data class PromptContext(
    /** Rolling summary produced by the background model for turns outside the verbatim window. */
    val summary: String = "",
    /** Active paragraph/selection from the open note when the user enabled active-selection sending. */
    val activeSelection: String = "",
    /** RAG-retrieved note excerpts, already formatted as short titled blocks. */
    val retrievedChunks: List<String> = emptyList(),
    /** Lazy-loading catalogue lines (id, title, tags, date); full notes are read through read_note. */
    val noteMetadata: List<String> = emptyList(),
    /** Text extracted and cached from attached page images so images need not be resent. */
    val extractedPages: List<String> = emptyList(),
    /** When true, older attachment turns become short placeholders instead of being re-sent. */
    val stripHistoryImages: Boolean = true,
)

/**
 * Pure, bounded helpers for the in-app LLM chatbot: page-spec parsing, prompt construction,
 * rolling-summary prompts and image-extraction prompts. Every user/model string is length-capped
 * before joining so a huge note or history cannot turn into an unbounded request or UI allocation.
 */
object LlmChat {
    const val MAX_CURRENT_PROMPT_CHARS = 8_000
    const val MAX_HISTORY_CHARS = 24_000
    const val MAX_MESSAGE_CHARS = 8_000
    const val MAX_PAGES = 10_000
    /** More selected pages than this are sent as one PDF instead of individual images. */
    const val PDF_PAGE_THRESHOLD = 5
    const val MAX_SUMMARY_CHARS = 1_200
    const val MAX_SELECTION_CHARS = 6_000
    const val MAX_RETRIEVED_CHARS = 10_000
    const val MAX_METADATA_CHARS = 6_000
    const val MAX_EXTRACTED_CHARS = 8_000
    const val MAX_CHAT_NAME_CHARS = 60
    const val IMAGE_EXTRACTION_MAX_BATCH = 4
    const val IMAGE_EXTRACTION_TOKENS_PER_PAGE = 600
    const val IMAGE_EXTRACTION_MAX_CHARS = 3_000

    /**
     * Static system instructions kept first and identical on every turn so providers that cache
     * prefixes (Anthropic explicit, OpenAI/Gemini implicit) can reuse the cached prompt.
     */
    const val SYSTEM_PROMPT =
        "You are a helpful assistant inside a handwriting note app. " +
            "Answer clearly in Markdown and be concise. " +
            "Write mathematics in LaTeX using \$...\$ inline and \\[...\\] display equations. " +
            "Attachments and retrieved excerpts come from the user's notes. " +
            "If a notes catalogue with note ids and a read_note tool is available, call read_note only when " +
            "the catalogue metadata is not enough to answer; never guess a note's contents. " +
            "If no page or note content is provided, say so and answer from the conversation or prompt."

    /** Static system instructions for background chat-history summarisation. */
    const val SUMMARIZER_SYSTEM_PROMPT =
        "You maintain a compact rolling summary of a chat about the user's notes. " +
            "Preserve decisions, facts, formulas and open questions. Write at most 110 words of plain text. " +
            "Do not add commentary or formatting."

    /** Static system instructions for naming a chat from its bounded context. */
    const val NAMER_SYSTEM_PROMPT =
        "You name chat conversations about the user's notes. Reply with only a concise descriptive title: " +
            "at most 6 words and 60 characters, no quotes, no Markdown, and no final punctuation."

    /** Prompt sent with a page image when extracting its readable text and visual description once. */
    const val IMAGE_EXTRACTION_PROMPT =
        "Extract the readable content of this note page for later text-only questions. " +
            "Keep handwriting transcription faithful, keep mathematical expressions in LaTeX, and add a brief " +
            "visual description of diagrams, drawings or layout that carries meaning. " +
            "Output concise plain text with 'Text:' and 'Visual:' sections. Do not invent content."

    /** Output budget for one grouped image-extraction request. */
    fun imageExtractionTokens(pageCount: Int): Int =
        IMAGE_EXTRACTION_TOKENS_PER_PAGE * pageCount.coerceIn(1, IMAGE_EXTRACTION_MAX_BATCH)

    /** Prompt for extracting several attached page images in one request to save quota. */
    fun imageExtractionPrompt(pageIndices: List<Int>): String {
        require(pageIndices.isNotEmpty()) { "no pages" }
        val pages = pageIndices.joinToString(", ") { (it + 1).toString() }
        return """The ${pageIndices.size} attached images are pages $pages of a handwritten note, in that order.
Extract the readable content of each page for later text-only questions. Return ONLY one flat JSON object with a single key "pages" whose value is an array with one entry per image, in the same order. Each entry has exactly two keys:
- "page": the 1-based page number from the list $pages;
- "text": concise plain text with 'Text:' (faithful handwriting transcription, mathematics in LaTeX) and 'Visual:' (brief description of diagrams, drawings or layout that carries meaning) sections. Do not invent content. For a blank or unreadable page use empty sections.
Output JSON only; no code fences or explanation.""".trimIndent()
    }

    /** Parse a grouped extraction; one trimmed entry per page or null when missing/blank. Never throws. */
    fun parseImageExtractionBatch(raw: String, pageIndices: List<Int>): List<String?> {
        val out = arrayOfNulls<String>(pageIndices.size)
        if (raw.isBlank() || pageIndices.isEmpty()) return out.toList()
        val clipped = raw.take(12_000 * pageIndices.size).trim()
        val items = batchItems(clipped) ?: return out.toList()
        val assigned = BooleanArray(pageIndices.size)
        for (item in items) {
            if (assigned.all { it }) break
            val value = sequenceOf("text", "extracted", "content", "summary")
                .mapNotNull { key ->
                    (item.opt(key) as? String)?.trim()?.takeIf { it.isNotEmpty() }
                }
                .firstOrNull()
            if (value == null && !item.has("text") && !item.has("extracted") && !item.has("content")) continue
            val pageNumber = when (val p = item.opt("page")) {
                is Number -> p.toInt()
                is String -> p.trim().toIntOrNull()
                else -> null
            }
            var target = pageNumber?.let { number -> pageIndices.indexOfFirst { it + 1 == number } } ?: -1
            if (target < 0 || assigned[target]) target = assigned.indexOfFirst { !it }
            if (target < 0) break
            assigned[target] = true
            out[target] = value?.take(IMAGE_EXTRACTION_MAX_CHARS)
        }
        return out.toList()
    }

    private fun batchItems(clipped: String): List<org.json.JSONObject>? {
        val objStart = clipped.indexOf('{')
        val objEnd = clipped.lastIndexOf('}')
        if (objStart >= 0 && objEnd > objStart) {
            runCatching { org.json.JSONObject(clipped.substring(objStart, objEnd + 1)) }.getOrNull()?.let { root ->
                val arr = root.optJSONArray("pages") ?: root.optJSONArray("results")
                if (arr != null) return (0 until minOf(arr.length(), IMAGE_EXTRACTION_MAX_BATCH * 4))
                    .mapNotNull { arr.optJSONObject(it) }
                return listOf(root)
            }
        }
        val arrStart = clipped.indexOf('[')
        val arrEnd = clipped.lastIndexOf(']')
        if (arrStart >= 0 && arrEnd > arrStart) {
            runCatching { org.json.JSONArray(clipped.substring(arrStart, arrEnd + 1)) }.getOrNull()?.let { arr ->
                return (0 until minOf(arr.length(), IMAGE_EXTRACTION_MAX_BATCH * 4))
                    .mapNotNull { arr.optJSONObject(it) }
            }
        }
        return null
    }

    /** True when a provider error looks like a quota/rate-limit rejection rather than a bad payload. */
    fun isQuotaFailure(message: String?): Boolean {
        val m = message.orEmpty().lowercase()
        return listOf(
            "quota", "rate limit", "rate_limit", "too many requests", "resource_exhausted", "429", "billing",
        ).any { it in m }
    }

    /** Parse the user's 1-based page field ("1-10", "1, 3, 5", empty = none) into valid 0-based pages. */
    fun resolvePages(spec: String, pageCount: Int): List<Int> =
        NoteLinkItem.parsePages(spec).take(MAX_PAGES).filter { it in 0 until pageCount }

    /** Whether [pageCount] selected pages should be combined into one PDF attachment. */
    fun attachmentsAsPdf(pageCount: Int): Boolean = pageCount > PDF_PAGE_THRESHOLD

    /** Default page field text for opening the chat on [currentPage] (1-based), or "" for none. */
    fun defaultPageSpec(currentPage: Int): String = if (currentPage <= 0) "" else currentPage.toString()

    /** Compact 1-based page label for UI hints, e.g. "2 pages: 1-2". */
    fun describePages(indices: List<Int>): String = NoteLinkItem.specFor(indices)

    /** Short label stored on a chat turn for its attachments (never the image payload itself). */
    fun attachmentLabel(indices: List<Int>): String = when {
        indices.isEmpty() -> ""
        attachmentsAsPdf(indices.size) -> "pages ${describePages(indices)} as one PDF"
        else -> "page(s) ${describePages(indices)} as image(s)"
    }

    /** Bound a summary/model reply string to the rolling-summary budget. */
    fun clampSummary(text: String): String =
        text.take(MAX_SUMMARY_CHARS).trim()

    /** Clean a chat title: one line, no Markdown/quotes/prefix, bounded at a word boundary. */
    fun cleanChatName(raw: String): String {
        val line = raw.lineSequence().map { it.trim() }.firstOrNull { it.isNotEmpty() } ?: return ""
        var s = line.replace(Regex("^[#>*\\-+\\s]+"), "")
        s = s.replace("**", "").replace("__", "").replace("`", "")
        s = s.replace(Regex("^(?:chat\\s+)?(?:title|name)\\s*[:\\-–—]\\s*", RegexOption.IGNORE_CASE), "")
        s = s.trim { it == '"' || it == '\'' || it == '“' || it == '”' || it == '‘' || it == '’' || it == '`' }
        s = s.replace(Regex("\\s+"), " ").trim().trimEnd('.', ':', ';', ',', '!', '?', '。', '！', '？')
        if (s.length > MAX_CHAT_NAME_CHARS) {
            val cut = s.substring(0, MAX_CHAT_NAME_CHARS)
            val at = cut.lastIndexOf(' ')
            s = (if (at >= 20) cut.substring(0, at) else cut).trimEnd('.', ':', ';', ',', '!', '?', ' ')
        }
        return s
    }

    /** Local automatic title from the first user prompt, or null when it has no usable words. */
    fun titleFromPrompt(prompt: String): String? {
        val line = prompt.lineSequence().map { it.trim() }.firstOrNull { it.isNotBlank() } ?: return null
        val stripped = line.replace(Regex("^[#>*\\-+\\s]+"), "").replace("`", "").replace("**", "")
        val words = stripped.split(Regex("\\s+")).filter { it.isNotBlank() }.take(8)
        if (words.isEmpty()) return null
        return cleanChatName(words.joinToString(" ")).takeIf { it.length >= 2 }
    }

    /** Model reply as a chat name; falls back to [fallback] when the reply is empty/garbage. */
    fun parseGeneratedName(raw: String, fallback: String): String =
        raw.lineSequence()
            .map(::cleanChatName)
            .firstOrNull { it.length >= 2 }
            ?: cleanChatName(fallback).ifBlank { "Chat" }

    /** Keep an automatically or manually chosen chat name unique among [taken], bounded in length. */
    fun uniqueChatName(base: String, taken: Collection<String>): String {
        val clean = cleanChatName(base).ifBlank { "Chat" }
        val used = taken.mapTo(HashSet()) { it.trim().lowercase() }
        if (clean.lowercase() !in used) return clean
        var n = 2
        while (true) {
            val suffix = " ($n)"
            val stem = clean.take((MAX_CHAT_NAME_CHARS - suffix.length).coerceAtLeast(1)).trimEnd()
            val candidate = "$stem$suffix"
            if (candidate.lowercase() !in used) return candidate
            n++
        }
    }

    /** Bounded request asking the LLM to name a chat from its note and message context. */
    fun namePrompt(noteTitle: String, currentName: String, messages: List<LlmChatMessage>): String {
        val out = StringBuilder(512)
        if (noteTitle.isNotBlank()) out.append("Note title: ").append(noteTitle.take(160)).append('\n')
        if (currentName.isNotBlank()) out.append("Current chat name: ").append(currentName.take(160)).append('\n')
        out.append("Chat context:\n")
        if (messages.isEmpty()) {
            out.append("(no messages yet)\n")
        } else {
            val picked = if (messages.size <= 8) messages else messages.take(2) + messages.takeLast(6)
            var used = 0
            for (msg in picked) {
                val text = msg.text.take(600).replace(Regex("\\s+"), " ").trim()
                if (text.isEmpty()) continue
                val line = "${if (msg.role == LlmChatRole.USER) "User" else "Assistant"}: $text\n"
                if (used + line.length > 5_000) break
                out.append(line)
                used += line.length
            }
        }
        out.append("Return only a short descriptive title for this chat.")
        return out.toString()
    }

    /** Build one bounded user prompt from history, optimisations and the current [prompt]. */
    fun buildPrompt(
        history: List<LlmChatMessage>,
        prompt: String,
        window: Int,
        rollingSummary: Boolean,
        trimFormatting: Boolean,
        context: PromptContext = PromptContext(),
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
        val summary = context.summary.take(MAX_SUMMARY_CHARS).trim().ifEmpty {
            if (rollingSummary && older.isNotEmpty()) localSummary(older) else ""
        }
        if (summary.isNotEmpty()) {
            out.append("Conversation summary:\n").append(summary).append("\n\n")
        }
        val metadata = context.noteMetadata.filter { it.isNotBlank() }
        if (metadata.isNotEmpty()) {
            out.append("Available notes (metadata only; call read_note with a note_id when full content is needed):\n")
            var used = 0
            for (line in metadata) {
                if (used + line.length > MAX_METADATA_CHARS) break
                out.append(line.take(400)).append('\n')
                used += line.length + 1
            }
            out.append('\n')
        }
        val retrieved = context.retrievedChunks.filter { it.isNotBlank() }
        if (retrieved.isNotEmpty()) {
            out.append("Relevant note excerpts:\n")
            var used = 0
            for (chunk in retrieved) {
                val body = clean(chunk.take(MAX_MESSAGE_CHARS)).take(2_500)
                if (used + body.length > MAX_RETRIEVED_CHARS) break
                out.append(body).append("\n\n")
                used += body.length + 2
            }
        }
        val selection = context.activeSelection.trim()
        if (selection.isNotEmpty()) {
            out.append("Active selection or paragraph in the current note:\n")
                .append(clean(selection.take(MAX_SELECTION_CHARS)))
                .append("\n\n")
        }
        val extracted = context.extractedPages.filter { it.isNotBlank() }
        if (extracted.isNotEmpty()) {
            out.append("Content extracted from attached page images:\n")
            var used = 0
            for (page in extracted) {
                val body = page.take(2_400)
                if (used + body.length > MAX_EXTRACTED_CHARS) break
                out.append(body).append("\n\n")
                used += body.length + 2
            }
        }
        if (recent.isNotEmpty()) {
            out.append("Conversation so far:\n")
            var used = 0
            for (msg in recent) {
                val text = clean(msg.text)
                val label = msg.attachmentLabel.trim().take(160)
                val attachment = if (label.isEmpty()) "" else if (context.stripHistoryImages) {
                    " [earlier attachment omitted: $label]"
                } else {
                    " [earlier attachment: $label]"
                }
                if (out.length + text.length + attachment.length > MAX_HISTORY_CHARS) break
                out.append(if (msg.role == LlmChatRole.USER) "User: " else "Assistant: ")
                    .append(text).append(attachment).append('\n')
                used += text.length + attachment.length
            }
            out.append('\n')
        }
        out.append("User: ").append(cleanPrompt)
        return out.toString().take(MAX_HISTORY_CHARS + MAX_CURRENT_PROMPT_CHARS + 8192)
    }

    /** Local fallback summary when no background model is configured or the summary call fails. */
    fun localSummary(messages: List<LlmChatMessage>, maxChars: Int = MAX_SUMMARY_CHARS): String {
        val out = StringBuilder()
        for (msg in messages.takeLast(8)) {
            val piece = msg.text.take(400).replace(Regex("\\s+"), " ").trim()
            if (piece.isEmpty()) continue
            if (out.length + piece.length + 10 > maxChars.coerceIn(120, MAX_SUMMARY_CHARS)) break
            if (out.isNotEmpty()) out.append(' ')
            out.append(if (msg.role == LlmChatRole.USER) "User: " else "Assistant: ")
            out.append(piece)
        }
        return clampSummary(out.toString())
    }

    /** User prompt asking the cheap background model to fold [messages] into [previousSummary]. */
    fun summaryPrompt(previousSummary: String, messages: List<LlmChatMessage>): String {
        val out = StringBuilder(512)
        out.append("Update the rolling summary of this conversation.\n")
        if (previousSummary.isNotBlank()) {
            out.append("Existing summary: ").append(previousSummary.take(MAX_SUMMARY_CHARS)).append("\n")
        }
        out.append("New messages to fold in:\n")
        var used = 0
        for (msg in messages) {
            val text = msg.text.take(2_000)
            val line = "${if (msg.role == LlmChatRole.USER) "User" else "Assistant"}: $text\n"
            if (used + line.length > 5_000) break
            out.append(line)
            used += line.length
        }
        return out.toString()
    }
}
