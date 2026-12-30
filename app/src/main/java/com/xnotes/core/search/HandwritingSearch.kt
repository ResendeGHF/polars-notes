package com.xnotes.core.search

import com.xnotes.core.geometry.Rect
import com.xnotes.core.model.Stroke

/** One OCR'd line/block of handwriting on a page, in page-space content coordinates. */
class HandwritingBlock(val text: String, val bounds: Rect) {
    /** Normalized search text, built once when OCR creates the block. */
    val search: SearchText = SearchText.of(text)
}

/** A page's handwriting snapshot to OCR: stable page id/signature plus the pen strokes on it. */
class HandwritingPage(
    val page: Int,
    val pageId: Long,
    val signature: Long,
    val language: String,
    val strokes: List<Stroke>,
)

private data class HandwritingCacheKey(val pageId: Long, val signature: Long, val language: String)

/** Bounded LRU of OCR'd page blocks, keyed by page identity, ink signature and language. */
class HandwritingSearchCache(private val maxPages: Int = 64) {
    private val map = object : LinkedHashMap<HandwritingCacheKey, List<HandwritingBlock>>(maxPages.coerceAtLeast(1), 0.75f, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<HandwritingCacheKey, List<HandwritingBlock>>): Boolean = size > maxPages
    }

    @Synchronized
    fun get(pageId: Long, signature: Long, language: String): List<HandwritingBlock>? =
        map[HandwritingCacheKey(pageId, signature, language)]

    @Synchronized
    fun put(pageId: Long, signature: Long, language: String, blocks: List<HandwritingBlock>) {
        map[HandwritingCacheKey(pageId, signature, language)] = blocks
    }

    @Synchronized
    fun clear() {
        map.clear()
    }
}
