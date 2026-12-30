package com.xnotes.platform

import com.xnotes.core.model.Stroke
import com.xnotes.core.search.HandwritingBlock
import com.xnotes.core.search.HandwritingLines

/**
 * On-device handwriting search OCR: groups a page's pen strokes into line blocks in O(n log n)
 * and runs the already-downloaded ML Kit Digital Ink model per line. It never downloads a model
 * or rasterizes the page; returns null when the language model is unavailable or the search was
 * cancelled. Call only on the dedicated handwriting background worker.
 */
object HandwritingSearch {
    fun recognizePage(strokes: List<Stroke>, language: String, cancelled: () -> Boolean): List<HandwritingBlock>? {
        if (!HandwritingOcr.modelReadyForSearch(language)) return null
        val lines = HandwritingLines.group(strokes)
        if (lines.isEmpty()) return emptyList()
        val out = ArrayList<HandwritingBlock>(lines.size)
        for (line in lines) {
            if (cancelled()) return null
            val candidates = runCatching { HandwritingOcr.recognizeCandidates(line.strokes, language) }.getOrNull()
                ?: return null
            val text = candidates.firstOrNull()?.trim().orEmpty()
            if (text.isNotEmpty()) out.add(HandwritingBlock(text, line.bounds))
        }
        return out
    }
}
