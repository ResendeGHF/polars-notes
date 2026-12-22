package com.xnotes.core.text

/**
 * Bounded, allocation-light text helpers for LLM prompts: strip formatting bloat, chunk a note for
 * RAG retrieval, and pick the few chunks most relevant to a query. Pure Kotlin so the behaviour is
 * pinned by JVM tests; every input is length-capped before any regex runs.
 */
object LlmText {
    const val MAX_INPUT_CHARS = 200_000
    const val MAX_CHUNKS = 500
    const val DEFAULT_CHUNK_CHARS = 800
    const val DEFAULT_TOP_K = 4

    // Kept simple and bounded so adversarial model/note text can't trigger pathological backtracking.
    private val HTML_TAG = Regex("<[^<>]{0,200}>")
    private val MARKDOWN_HEADING = Regex("(?m)^[ \\t]{0,3}#{1,6}[ \\t]+")
    private val MARKDOWN_EMPHASIS = Regex("(\\*\\*|__|~~|`)([^\\n]{1,200}?)\\1")
    private val MARKDOWN_LINK = Regex("\\[([^\\]\\n]{1,200})]\\([^)\\n]{1,300}\\)")
    private val WHITESPACE = Regex("[ \\t\\x0B\\f\\r]+")

    /** Remove HTML tags and common Markdown wrappers, keeping plain text compact for prompts. */
    fun trimFormatting(text: String): String {
        var s = text.take(MAX_INPUT_CHARS)
        s = HTML_TAG.replace(s, " ")
        s = MARKDOWN_HEADING.replace(s, "")
        s = MARKDOWN_EMPHASIS.replace(s) { it.groupValues[2] }
        s = MARKDOWN_LINK.replace(s) { it.groupValues[1] }
        s = s.lines().joinToString("\n") { line -> WHITESPACE.replace(line.trim(), " ") }
        s = s.replace(Regex("\\n{3,}"), "\n\n")
        return s.trim()
    }

    /** Split into heading/paragraph-aware chunks of at most [maxChars], capped for memory safety. */
    fun chunk(text: String, maxChars: Int = DEFAULT_CHUNK_CHARS): List<String> {
        val limit = maxChars.coerceIn(100, 8000)
        val source = text.take(MAX_INPUT_CHARS)
        if (source.isBlank()) return emptyList()
        val out = ArrayList<String>()
        val current = StringBuilder()
        fun flush() {
            if (current.isNotBlank()) out.add(current.toString().trim())
            current.setLength(0)
        }
        // Paragraphs and headings first; oversized paragraphs split on line/word boundaries.
        for (block in source.split(Regex("\\n\\s*\\n"))) {
            val b = block.trim()
            if (b.isEmpty()) continue
            if (current.isNotEmpty() && current.length + 2 + b.length > limit) flush()
            if (b.length <= limit) {
                if (current.isNotEmpty()) current.append("\n\n")
                current.append(b)
            } else {
                flush()
                var i = 0
                while (i < b.length) {
                    val end = minOf(b.length, i + limit)
                    val cut = if (end < b.length) {
                        val line = b.lastIndexOf('\n', end - 1)
                        val space = b.lastIndexOf(' ', end - 1)
                        maxOf(line, space).takeIf { it > i + limit / 3 } ?: end
                    } else end
                    out.add(b.substring(i, cut).trim())
                    if (out.size >= MAX_CHUNKS) return out
                    i = if (cut <= i) end else cut + 1
                }
            }
            if (out.size >= MAX_CHUNKS) break
        }
        flush()
        return if (out.size > MAX_CHUNKS) out.subList(0, MAX_CHUNKS) else out
    }

    /** Plain token-overlap retrieval over [chunks], returning at most [topK] in relevance order. */
    fun retrieve(query: String, chunks: List<String>, topK: Int = DEFAULT_TOP_K): List<String> {
        val k = topK.coerceIn(1, 10)
        if (chunks.isEmpty()) return emptyList()
        val tokens = tokenize(query)
        if (tokens.isEmpty()) return chunks.take(k)
        return chunks.asSequence()
            .map { it to score(tokens, it) }
            .filter { it.second > 0 }
            .sortedByDescending { it.second }
            .take(k)
            .map { it.first }
            .toList()
    }

    private fun tokenize(text: String): Set<String> =
        text.take(MAX_INPUT_CHARS)
            .lowercase()
            .split(Regex("[^\\p{L}\\p{N}_]+"))
            .asSequence()
            .filter { it.length in 2..48 }
            .take(256)
            .toSet()

    private fun score(query: Set<String>, chunk: String): Int {
        val seen = HashSet<String>()
        for (t in tokenize(chunk)) if (t in query) seen += t
        return seen.size
    }
}
