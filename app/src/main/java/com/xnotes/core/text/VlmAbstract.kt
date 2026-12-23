package com.xnotes.core.text

import com.xnotes.core.model.NoteMeta
import org.json.JSONArray
import org.json.JSONObject

/**
 * Vision-model abstract/keyword generation: prompt, strict bounded parser, and whole-note merge.
 * Pure Kotlin with JVM tests. The result is bounded and normalized before it becomes editable
 * [NoteMeta]; raw model output never reaches note storage unfiltered.
 */
object VlmAbstract {
    const val MAX_RAW_CHARS = 16_000
    const val MAX_OUTPUT_TOKENS = 768
    const val MAX_BATCH_PAGES = 4
    const val MAX_ABSTRACT_CHARS = 1200
    const val MAX_KEYWORDS = 12
    const val MAX_KEYWORD_CHARS = 48

    /** Output budget for one grouped request, allowing room for low-effort thinking plus JSON. */
    fun outputTokensFor(pageCount: Int): Int =
        MAX_OUTPUT_TOKENS * pageCount.coerceIn(1, MAX_BATCH_PAGES)

    /** Immutable per-page result returned by [parsePage] and [merge]. */
    data class PageSummary(val abstractText: String, val keywords: List<String>) {
        fun toNoteMeta(): NoteMeta = NoteMeta(
            abstractText = abstractText.take(VlmAbstract.MAX_ABSTRACT_CHARS).trim(),
            keywords = keywords.take(VlmAbstract.MAX_KEYWORDS).map { it.take(VlmAbstract.MAX_KEYWORD_CHARS) },
        ).normalized()
    }

    fun promptFor(pageIndex: Int, pageCount: Int): String =
        """Read page ${pageIndex + 1} of $pageCount of a handwritten note and return ONLY one flat JSON object with exactly two keys:
- "abstract": one or two concise plain-text sentences describing what this page contains. No markdown, no commentary, max 200 characters.
- "keywords": an array of up to 6 short topical keywords or phrases (no hashtags, no duplicates, max 32 characters each).
Ignore drawings and doodles unless they are central content. Write in the note's language. If the page is blank or unreadable, return {"abstract":"","keywords":[]}.
Output JSON only; no code fences or explanation.""".trimIndent()

    /** Prompt for several page images sent in one request, keeping request count down on tight quotas. */
    fun promptForBatch(pageIndices: List<Int>, pageCount: Int): String {
        require(pageIndices.isNotEmpty()) { "no pages" }
        val pages = pageIndices.joinToString(", ") { (it + 1).toString() }
        return """The ${pageIndices.size} attached images are pages $pages of $pageCount of a handwritten note, in that order.
Return ONLY one flat JSON object with a single key "pages" whose value is an array with one entry per image, in the same order. Each entry has exactly three keys:
- "page": the 1-based page number from the list $pages;
- "abstract": one or two concise plain-text sentences describing what that page contains. No markdown, no commentary, max 200 characters.
- "keywords": an array of up to 6 short topical keywords or phrases (no hashtags, no duplicates, max 32 characters each).
Ignore drawings and doodles unless they are central content. Write in the note's language. For a blank or unreadable page include its entry with "abstract":"" and "keywords":[].
Output JSON only; no code fences or explanation.""".trimIndent()
    }

    /** Parse one page's answer, or null when it holds no usable summary. Never throws. */
    fun parsePage(raw: String, trimFormatting: Boolean = true): PageSummary? {
        if (raw.isBlank()) return null
        val clipped = raw.take(MAX_RAW_CHARS).trim()
        val start = clipped.indexOf('{')
        val end = clipped.lastIndexOf('}')
        if (start < 0 || end <= start) return null
        val obj = runCatching { JSONObject(clipped.substring(start, end + 1)) }.getOrNull() ?: return null
        return parseSummary(obj, trimFormatting)
    }

    /**
     * Parse a grouped answer [raw] for [pageIndices]. Returns one slot per requested page: a
     * summary (possibly empty for a deliberately blank page) or null when that page was missing
     * or unreadable so the caller can ask for it alone. Never throws.
     */
    fun parseBatch(raw: String, pageIndices: List<Int>, trimFormatting: Boolean = true): List<PageSummary?> {
        val out = arrayOfNulls<PageSummary>(pageIndices.size)
        if (raw.isBlank() || pageIndices.isEmpty()) return out.toList()
        val clipped = raw.take(MAX_RAW_CHARS * pageIndices.size).trim()
        val items = extractBatchItems(clipped) ?: return out.toList()
        val assigned = BooleanArray(pageIndices.size)
        for (item in items) {
            if (assigned.all { it }) break
            val summary = parseSummary(item, trimFormatting)
            val hasFields = item.has("abstract") || item.has("summary") || item.has("keywords")
            if (!hasFields) continue
            val pageNumber = when (val p = item.opt("page")) {
                is Number -> p.toInt()
                is String -> p.trim().toIntOrNull()
                else -> null
            }
            var target = pageNumber?.let { number -> pageIndices.indexOfFirst { it + 1 == number } } ?: -1
            if (target < 0 || assigned[target]) target = assigned.indexOfFirst { !it }
            if (target < 0) break
            assigned[target] = true
            out[target] = summary ?: PageSummary("", emptyList())
        }
        return out.toList()
    }

    private fun extractBatchItems(clipped: String): List<JSONObject>? {
        val objStart = clipped.indexOf('{')
        val objEnd = clipped.lastIndexOf('}')
        if (objStart >= 0 && objEnd > objStart) {
            runCatching { JSONObject(clipped.substring(objStart, objEnd + 1)) }.getOrNull()?.let { root ->
                val arr = root.optJSONArray("pages") ?: root.optJSONArray("results")
                if (arr != null) return objects(arr)
                return listOf(root)
            }
        }
        val arrStart = clipped.indexOf('[')
        val arrEnd = clipped.lastIndexOf(']')
        if (arrStart >= 0 && arrEnd > arrStart) {
            runCatching { JSONArray(clipped.substring(arrStart, arrEnd + 1)) }.getOrNull()?.let { return objects(it) }
        }
        return null
    }

    private fun objects(arr: JSONArray): List<JSONObject> =
        (0 until minOf(arr.length(), MAX_BATCH_PAGES * 4)).mapNotNull { arr.optJSONObject(it) }

    private fun parseSummary(obj: JSONObject, trimFormatting: Boolean): PageSummary? {
        val abstractRaw = (obj.opt("abstract") as? String).orEmpty().ifBlank { (obj.opt("summary") as? String).orEmpty() }
        val keywordValue = obj.opt("keywords")
        val rawKeywords: List<String> = when (keywordValue) {
            is JSONArray -> (0 until minOf(keywordValue.length(), MAX_KEYWORDS * 2))
                .mapNotNull { (keywordValue.opt(it) as? String)?.takeIf { s -> s.isNotBlank() } }
            is String -> keywordValue.split(',', ';', '\n')
            else -> emptyList()
        }
        val summary = cleanAbstract(abstractRaw, trimFormatting)
        val keywords = buildList {
            val seen = HashSet<String>()
            for (entry in rawKeywords) {
                if (size >= MAX_KEYWORDS) break
                val k = cleanKeyword(entry)
                if (k.isNotEmpty() && seen.add(k.lowercase())) add(k)
            }
        }
        return if (summary.isEmpty() && keywords.isEmpty()) null else PageSummary(summary, keywords)
    }

    /** Merge per-page summaries into one bounded note summary; deduplicates repeated text/keywords. */
    fun merge(parts: List<PageSummary>): PageSummary? {
        if (parts.isEmpty()) return null
        val abstracts = LinkedHashSet<String>()
        val keywords = LinkedHashMap<String, String>()
        for (part in parts) {
            val a = cleanAbstract(part.abstractText, trimFormatting = false)
            if (a.isNotEmpty()) abstracts.add(a)
            for (k in part.keywords) {
                if (keywords.size >= MAX_KEYWORDS) break
                val cleaned = cleanKeyword(k)
                if (cleaned.isNotEmpty()) keywords.putIfAbsent(cleaned.lowercase(), cleaned)
            }
        }
        val mergedAbstract = cap(abstracts.joinToString(" "), MAX_ABSTRACT_CHARS)
        val list = keywords.values.toList()
        return if (mergedAbstract.isEmpty() && list.isEmpty()) null else PageSummary(mergedAbstract, list)
    }

    private fun cleanAbstract(raw: String, trimFormatting: Boolean): String {
        var s = raw.take(MAX_RAW_CHARS).trim()
        if (s.startsWith("```")) s = s.substringAfter('\n', s).trim().removeSuffix("```").trim()
        if (trimFormatting) s = LlmText.trimFormatting(s)
        s = s.lines().map { it.trim() }.filter { it.isNotEmpty() }.joinToString(" ")
        return cap(s, MAX_ABSTRACT_CHARS)
    }

    private fun cleanKeyword(raw: String): String {
        var s = raw.take(MAX_RAW_CHARS).trim().removePrefix("#").trim()
        s = s.lines().joinToString(" ") { it.trim() }
        s = s.replace(Regex("\\s+"), " ")
        return cap(s, MAX_KEYWORD_CHARS)
    }

    private fun cap(text: String, max: Int): String {
        if (text.length <= max) return text
        val cut = text.substring(0, max)
        val breakAt = cut.lastIndexOf(' ')
        return (if (breakAt > max * 2 / 3) cut.substring(0, breakAt) else cut).trimEnd()
    }
}
