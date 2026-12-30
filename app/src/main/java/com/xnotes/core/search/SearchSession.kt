package com.xnotes.core.search

import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.Executor

/** Typed text to search: [source] in [target], whose char i lies on note page [pageOf] (i). */
class TypedText(val target: SearchTarget, val source: String, val pageOf: (Int) -> Int)

/** What a search reads. [pdfPages], [typedTexts] and [handwritingPages] are called on the main thread; [pdfText] and [handwritingBlocks] on background workers. */
interface SearchCorpus {
    /** For each note page, the page of its PDF it shows, or -1. */
    fun pdfPages(): IntArray

    /** The flow's paragraphs, then the text boxes, as they are now. */
    fun typedTexts(): List<TypedText>

    /** PDF page [index]'s text, read now; null when it has none. Blocks. */
    fun pdfText(index: Int): SearchText?

    /** Handwriting snapshots to OCR, or empty when handwriting search is off. Called on the main thread. */
    fun handwritingPages(): List<HandwritingPage> = emptyList()

    /** OCR'd line blocks for [page], read/cached off the main thread; null when unavailable or cancelled. */
    fun handwritingBlocks(page: HandwritingPage, cancelled: () -> Boolean): List<HandwritingBlock>? = null
}

/** The main thread, as a session posts to it. */
interface UiThread {
    fun post(r: Runnable)

    fun postDelayed(r: Runnable, delayMs: Long)

    fun cancel(r: Runnable)
}

/**
 * One search of a note, from the Search tab opening until it closes. A query waits for typing to
 * pause, then a scan on [worker] finds the typed text's matches at once and reads the PDF a page at
 * a time, from the page in view to the end and round to it again, publishing results as they grow.
 * Handwriting OCR, when enabled, runs lazily on [handwritingWorker] (separate from the search/PDF
 * worker), only for pages that actually carry ink, and merges hits as each page finishes; disabling
 * handwriting makes the scan identical to the typed/PDF only path. A newer query or [close] ends a
 * scan. The PDF pages' texts stay for later queries until [close]: they are what the session holds
 * in RAM.
 */
class SearchSession(
    private val corpus: SearchCorpus,
    private val ui: UiThread,
    private val worker: Executor,
    private val maxHits: Int = MAX_HITS,
    private val handwritingWorker: Executor = worker,
) {
    /** The latest results, on the main thread; null once the query is empty. */
    var onResults: (SearchResults?) -> Unit = {}

    private val pdfTexts = ConcurrentHashMap<Int, SearchText>()

    /** Bumped by every scan and by [close]; a scan whose number moved on stops. */
    @Volatile private var generation = 0
    private var closed = false
    private var pending: SearchQuery? = null
    private var pendingFrom = 0

    private val start = Runnable {
        val q = pending ?: return@Runnable
        pending = null
        scan(q, pendingFrom)
    }

    /** Looks for [query] from note page [fromPage] once typing pauses, or [now]. */
    fun search(query: SearchQuery, fromPage: Int, now: Boolean = false) {
        if (closed) return
        ui.cancel(start)
        if (query.isEmpty) {
            pending = null
            generation++
            onResults(null)
            return
        }
        pending = query
        pendingFrom = fromPage
        if (now) start.run() else ui.postDelayed(start, DEBOUNCE_MS)
    }

    /** Ends the search and lets go of the texts read. */
    fun close() {
        closed = true
        generation++
        pending = null
        ui.cancel(start)
        pdfTexts.clear()
    }

    private fun scan(query: SearchQuery, fromPage: Int) {
        val gen = ++generation
        val pdfPages = corpus.pdfPages()
        val typed = corpus.typedTexts()
        val handPages = corpus.handwritingPages()
        worker.execute { Scan(gen, query, fromPage, pdfPages, typed, handPages).run() }
    }

    private inner class Scan(
        private val gen: Int,
        private val query: SearchQuery,
        private val fromPage: Int,
        private val pdfPages: IntArray,
        private val typed: List<TypedText>,
        handPages: List<HandwritingPage>,
    ) {
        private val n = pdfPages.size
        private val lock = Any()
        private val byPage: Array<MutableList<SearchHit>> = Array(n) { ArrayList() }
        private val handByPage: Array<HandwritingPage?> =
            arrayOfNulls<HandwritingPage>(n).also { arr -> for (p in handPages) if (p.page in 0 until n) arr[p.page] = p }
        private val pdfPending = BooleanArray(n) { pdfPages[it] >= 0 }
        private val handPending = BooleanArray(n) { handByPage[it] != null }
        private val complete = BooleanArray(n) { !pdfPending[it] && !handPending[it] }
        private val toRead = pdfPending.count { it } + handPending.count { it }
        private var read = 0
        private var count = 0
        private var capped = false
        private var lastPublish = 0L
        private var pdfShown = false
        private var handwritingUnavailable = false
        private var pdfDone = false
        private var handDone = true

        private val live: Boolean get() = generation == gen

        fun run() {
            val initial = Array(n) { ArrayList<SearchHit>() }
            for (t in typed) {
                if (!live) return
                val text = SearchText.of(t.source)
                val m = text.find(query)
                for (k in m.indices step 2) {
                    val page = t.pageOf(text.sourceStart(m[k]))
                    if (page !in 0 until n) continue
                    if (count == maxHits) {
                        capped = true
                        break
                    }
                    initial[page] += SearchHit(page, t.target, text, m[k], m[k + 1])
                    count++
                }
            }
            synchronized(lock) {
                for (p in 0 until n) byPage[p].addAll(initial[p])
            }
            publish(force = true)

            if (!isCapped() && handByPage.any { it != null }) {
                synchronized(lock) { handDone = false }
                handwritingWorker.execute { runHandwriting() }
            }

            for (step in 0 until n) {
                if (isCapped()) break
                val p = (fromPage.coerceIn(0, maxOf(n - 1, 0)) + step) % n
                val pdf = pdfPages[p]
                if (pdf < 0) continue
                if (!live) return
                val text = pdfTexts[pdf] ?: corpus.pdfText(pdf)?.also { pdfTexts[pdf] = it }
                if (!live) return
                val found = text?.find(query) ?: IntArray(0)
                var showPdf = false
                synchronized(lock) {
                    if (found.size >= 2) {
                        val fresh = ArrayList<SearchHit>(found.size / 2)
                        for (k in found.indices step 2) {
                            if (count == maxHits) {
                                capped = true
                                break
                            }
                            fresh += SearchHit(p, SearchTarget.Pdf, text!!, found[k], found[k + 1])
                            count++
                        }
                        if (fresh.isNotEmpty()) {
                            val merged = ArrayList<SearchHit>(fresh.size + byPage[p].size)
                            merged.addAll(fresh)
                            merged.addAll(byPage[p])
                            byPage[p] = merged
                            if (!pdfShown) {
                                showPdf = true
                                pdfShown = true
                            }
                        }
                    }
                    pdfPending[p] = false
                    if (!handPending[p]) complete[p] = true
                    read++
                }
                publish(force = showPdf)
            }
            finishPdf()
        }

        private fun runHandwriting() {
            val order = ArrayList<Int>()
            val startPage = fromPage.coerceIn(0, maxOf(n - 1, 0))
            for (step in 0 until n) {
                val p = (startPage + step) % n
                if (handByPage[p] != null) order.add(p)
            }
            for (p in order) {
                if (!live) return
                if (isCapped()) break
                val hp = handByPage[p] ?: continue
                val blocks = runCatching { corpus.handwritingBlocks(hp) { !live } }.getOrNull()
                if (!live) return
                if (isCapped()) break
                if (blocks == null) {
                    synchronized(lock) {
                        handwritingUnavailable = true
                        var skipped = 0
                        for (q in 0 until n) {
                            if (!handPending[q]) continue
                            handPending[q] = false
                            skipped++
                            if (!pdfPending[q]) complete[q] = true
                        }
                        read += skipped
                    }
                    publish(force = true)
                    break
                }
                val found = findHandwriting(p, blocks)
                var added = false
                synchronized(lock) {
                    if (found.isNotEmpty()) {
                        val list = byPage[p]
                        for (hit in found) {
                            if (count == maxHits) {
                                capped = true
                                break
                            }
                            list.add(hit)
                            count++
                            added = true
                        }
                    }
                    handPending[p] = false
                    if (!pdfPending[p]) complete[p] = true
                    read++
                }
                publish(force = added)
            }
            finishHandwriting()
        }

        private fun findHandwriting(page: Int, blocks: List<HandwritingBlock>): List<SearchHit> {
            var out: ArrayList<SearchHit>? = null
            for (block in blocks) {
                val text = block.search
                if (text.length == 0) continue
                val m = text.find(query)
                if (m.isEmpty()) continue
                val list = out ?: ArrayList<SearchHit>().also { out = it }
                for (k in m.indices step 2) {
                    list += SearchHit(page, SearchTarget.Handwriting(block.bounds), text, m[k], m[k + 1])
                }
            }
            return out ?: emptyList()
        }

        private fun isCapped(): Boolean = synchronized(lock) { capped || count >= maxHits }

        private fun finishPdf() {
            synchronized(lock) {
                pdfDone = true
                if (!live || closed) return
                publishLocked(force = true, done = handDone)
            }
        }

        private fun finishHandwriting() {
            synchronized(lock) {
                handDone = true
                if (!live || closed) return
                publishLocked(force = true, done = pdfDone)
            }
        }

        private fun publish(force: Boolean, done: Boolean = false) {
            synchronized(lock) {
                if (!live || closed) return
                publishLocked(force, done)
            }
        }

        /** Caller holds [lock]. */
        private fun publishLocked(force: Boolean, done: Boolean) {
            val now = System.nanoTime()
            if (!force && now - lastPublish < PUBLISH_NS) return
            lastPublish = now
            val pages = Array(n) { byPage[it].toList() }
            val results = SearchResults(
                query, pages, complete.copyOf(), read, toRead,
                done = done && pdfDone && handDone,
                capped = capped,
                handwritingUnavailable = handwritingUnavailable,
            )
            ui.post { if (live && !closed) onResults(results) }
        }
    }

    companion object {
        /** How long typing must pause before a query is looked for. */
        const val DEBOUNCE_MS = 250L

        /** The most matches a search keeps. */
        const val MAX_HITS = 10_000

        /** How often a scan shows its progress. */
        private const val PUBLISH_NS = 100_000_000L
    }
}
