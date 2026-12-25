package com.xnotes.core.text

import com.xnotes.core.infinite.InfiniteDocument
import com.xnotes.core.model.CanvasItem
import com.xnotes.core.model.Document
import com.xnotes.core.model.Labelled
import com.xnotes.core.model.StickyNoteItem
import com.xnotes.core.model.TextItem

/**
 * Plain text extraction for local LLM/RAG indexing: the flow's typed paragraphs, then every
 * text-bearing item on the pages or infinite canvas. Bounded by [LlmText.MAX_INPUT_CHARS].
 */
object NoteText {
    fun fromDocument(doc: Document): String = buildString {
        val flow = doc.flow.plainText().trim()
        if (flow.isNotEmpty()) append(flow)
        for (page in doc.pages) {
            for (item in page.items) {
                if (item.omittedBy != 0) continue
                val text = itemText(item) ?: continue
                if (isNotEmpty()) append("\n")
                append(text)
                if (length >= LlmText.MAX_INPUT_CHARS) return@buildString
            }
        }
    }.take(LlmText.MAX_INPUT_CHARS)

    fun fromInfinite(doc: InfiniteDocument): String = buildString {
        for (item in doc.items) {
            val text = itemText(item) ?: continue
            if (isNotEmpty()) append("\n")
            append(text)
            if (length >= LlmText.MAX_INPUT_CHARS) return@buildString
        }
    }.take(LlmText.MAX_INPUT_CHARS)

    fun itemText(item: CanvasItem): String? = when (item) {
        is TextItem -> item.text.trim().takeIf { it.isNotEmpty() }?.let { text ->
            if (item.math) {
                val display = text.contains('\n') || text.length > 60
                if (display) "\\[\n$text\n\\]" else "\$${text}\$"
            } else text
        }
        is StickyNoteItem -> item.text.trim().takeIf { it.isNotEmpty() }
        is Labelled -> item.label?.text?.trim()?.takeIf { it.isNotEmpty() }
        else -> null
    }?.take(MAX_ITEM_CHARS)

    private const val MAX_ITEM_CHARS = 20_000
}
