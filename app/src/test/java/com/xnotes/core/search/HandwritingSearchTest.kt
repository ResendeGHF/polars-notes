package com.xnotes.core.search

import com.xnotes.core.geometry.Pt
import com.xnotes.core.geometry.Rect
import com.xnotes.core.model.Stroke
import com.xnotes.core.stroke.Sample
import com.xnotes.core.tools.Tool
import com.xnotes.core.tools.ToolConfig
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.concurrent.Executor

class HandwritingSearchTest {

    private fun stroke(x0: Double, y0: Double, x1: Double, y1: Double): Stroke =
        Stroke(Tool.PEN, ToolConfig(), listOf(Sample(x0, y0, 1.0), Sample((x0 + x1) / 2.0, (y0 + y1) / 2.0, 1.0), Sample(x1, y1, 1.0)))

    @Test fun groupsStrokesIntoReadingOrderLinesAndSplitsWideBlocks() {
        val s1 = stroke(200.0, 20.0, 260.0, 50.0) // second word, same line
        val s0 = stroke(20.0, 20.0, 80.0, 50.0)
        val s2 = stroke(30.0, 90.0, 100.0, 120.0)
        val s3 = stroke(400.0, 20.0, 470.0, 50.0) // far right: separate block
        val lines = HandwritingLines.group(listOf(s1, s2, s3, s0))
        assertEquals(3, lines.size)
        assertSame(s0, lines[0].strokes.first())
        assertSame(s1, lines[0].strokes.last())
        assertEquals(18.0, lines[0].bounds.left, 0.001)
        assertEquals(18.0, lines[0].bounds.top, 1e-6)
        assertEquals(262.0, lines[0].bounds.right, 0.001)
        assertSame(s3, lines[1].strokes.single())
        assertSame(s2, lines[2].strokes.single())
    }

    @Test fun pageCacheIsBoundedAndClearable() {
        val cache = HandwritingSearchCache(maxPages = 2)
        cache.put(1, 10, "en", listOf(HandwritingBlock("one", Rect(0.0, 0.0, 10.0, 10.0))))
        cache.put(2, 10, "en", listOf(HandwritingBlock("two", Rect(0.0, 0.0, 10.0, 10.0))))
        assertNotNull(cache.get(1, 10, "en"))
        cache.put(3, 10, "en", listOf(HandwritingBlock("three", Rect(0.0, 0.0, 10.0, 10.0))))
        assertNull("least recently used page is evicted", cache.get(2, 10, "en"))
        assertNull("language is part of the key", cache.get(1, 10, "pt-BR"))
        cache.clear()
        assertNull(cache.get(1, 10, "en"))
    }

    private class FakeUi : UiThread {
        private val queue = ArrayDeque<Runnable>()
        override fun post(r: Runnable) { queue += r }
        override fun postDelayed(r: Runnable, delayMs: Long) { queue += r }
        override fun cancel(r: Runnable) { queue.remove(r) }
        fun drain() { while (queue.isNotEmpty()) queue.removeFirst().run() }
    }

    private class ManualExecutor : Executor {
        val tasks = ArrayDeque<Runnable>()
        override fun execute(command: Runnable) { tasks += command }
        fun runNext() { tasks.removeFirst().run() }
    }

    private class HandCorpus(
        private val pages: IntArray,
        private val pdf: Map<Int, String> = emptyMap(),
        private val typed: List<TypedText> = emptyList(),
        private val hand: List<HandwritingPage> = emptyList(),
    ) : SearchCorpus {
        val handReads = ArrayList<Int>()
        var blocks: (HandwritingPage, () -> Boolean) -> List<HandwritingBlock>? = { p, _ ->
            listOf(
                HandwritingBlock("hello", Rect(10.0, 10.0, 60.0, 30.0)),
                HandwritingBlock("world", Rect(10.0, 50.0, 60.0, 70.0)),
            )
        }
        override fun pdfPages(): IntArray = pages
        override fun typedTexts(): List<TypedText> = typed
        override fun pdfText(index: Int): SearchText? = pdf[index]?.let { SearchText.of(it) }
        override fun handwritingPages(): List<HandwritingPage> = if (hand.isEmpty()) emptyList() else hand
        override fun handwritingBlocks(page: HandwritingPage, cancelled: () -> Boolean): List<HandwritingBlock>? {
            handReads += page.page
            return blocks(page, cancelled)
        }
    }

    private fun handPage(index: Int, uid: Long = index.toLong() + 1) =
        HandwritingPage(index, uid, 100L + index, "en", listOf(stroke(10.0, 10.0, 60.0, 30.0)))

    @Test fun handwritingResultsMergeWithoutBlockingTypedOrPdfResults() {
        val ui = FakeUi()
        val handWorker = ManualExecutor()
        val corpus = HandCorpus(
            pages = intArrayOf(0),
            pdf = mapOf(0 to "typed hello"),
            typed = listOf(TypedText(SearchTarget.Flow(0), "hello", { 0 })),
            hand = listOf(handPage(0)),
        )
        val results = ArrayList<SearchResults?>()
        val s = SearchSession(corpus, ui, Executor { it.run() }, SearchSession.MAX_HITS, handWorker).also { it.onResults = { r -> results += r } }
        s.search(SearchQuery("hello"), 0, now = true)
        ui.drain()
        // Typed + PDF are already there before the OCR worker runs.
        assertTrue(results.isNotEmpty())
        assertEquals(2, results.last()!!.count)
        assertFalse("scan stays open while OCR is pending", results.last()!!.done)
        assertTrue(handWorker.tasks.isNotEmpty())
        handWorker.runNext()
        ui.drain()
        val final = results.last()!!
        assertTrue(final.done)
        assertEquals(3, final.count)
        val hw = final.hitsOn(0).last()
        assertTrue(hw.target is SearchTarget.Handwriting)
        assertEquals("hello", hw.text.text.substring(hw.start, hw.end))
        assertSame(hw, final.hit(2))
        assertEquals("hello", SearchSnippet.of(hw).text.substring(SearchSnippet.of(hw).matchStart, SearchSnippet.of(hw).matchEnd))
    }

    @Test fun aNewQueryCancelsPendingHandwritingOcr() {
        val ui = FakeUi()
        val handWorker = ManualExecutor()
        val corpus = HandCorpus(
            pages = intArrayOf(-1), typed = listOf(TypedText(SearchTarget.Flow(0), "alpha beta", { 0 })),
            hand = listOf(handPage(0)),
        )
        corpus.blocks = { _, cancel ->
            if (cancel()) null else listOf(HandwritingBlock(if (cancel()) "" else "beta", Rect(0.0, 0.0, 10.0, 10.0)))
        }
        val results = ArrayList<SearchResults?>()
        val s = SearchSession(corpus, ui, Executor { it.run() }, SearchSession.MAX_HITS, handWorker).also { it.onResults = { r -> results += r } }
        s.search(SearchQuery("alpha"), 0, now = true)
        ui.drain()
        val stale = handWorker.tasks.removeFirst()
        s.search(SearchQuery("beta"), 0, now = true)
        ui.drain()
        stale.run()
        handWorker.runNext()
        ui.drain()
        val last = results.last()!!
        assertEquals("beta", last.query.text)
        assertTrue(last.done)
        assertEquals(2, last.count) // typed "beta" plus OCR "beta", no stale alpha hit
        assertTrue(last.hitsOn(0).any { it.target is SearchTarget.Handwriting })
    }

    @Test fun unavailableModelKeepsTypedAndPdfResultsAndIsReported() {
        val ui = FakeUi()
        val handWorker = ManualExecutor()
        val corpus = HandCorpus(
            pages = intArrayOf(-1),
            typed = listOf(TypedText(SearchTarget.Flow(0), "note", { 0 })),
            hand = listOf(handPage(0)),
        )
        corpus.blocks = { _, _ -> null }
        val results = ArrayList<SearchResults?>()
        val s = SearchSession(corpus, ui, Executor { it.run() }, SearchSession.MAX_HITS, handWorker).also { it.onResults = { r -> results += r } }
        s.search(SearchQuery("note"), 0, now = true)
        ui.drain()
        assertFalse(results.last()!!.done)
        handWorker.runNext()
        ui.drain()
        val final = results.last()!!
        assertTrue(final.done)
        assertTrue(final.handwritingUnavailable)
        assertEquals(1, final.count)
        assertEquals(SearchTarget.Flow(0), final.hit(0).target)
    }

    @Test fun noHandwritingPagesRunsExactlyTheTypedPdfScan() {
        val ui = FakeUi()
        val corpus = HandCorpus(pages = intArrayOf(0), pdf = mapOf(0 to "plain"))
        val original = Executor { it.run() }
        var handTaskQueued = false
        val handWorker = Executor { handTaskQueued = true; it.run() }
        val results = ArrayList<SearchResults?>()
        val s = SearchSession(corpus, ui, original, SearchSession.MAX_HITS, handWorker).also { it.onResults = { r -> results += r } }
        s.search(SearchQuery("plain"), 0, now = true)
        ui.drain()
        assertFalse(handTaskQueued)
        assertTrue(results.last()!!.done)
        assertFalse(results.last()!!.handwritingUnavailable)
        assertEquals(1, results.last()!!.count)
    }
}
