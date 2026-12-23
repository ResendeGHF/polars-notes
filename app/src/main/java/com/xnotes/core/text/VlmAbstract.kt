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
    const val MAX_OUTPUT_TOKENS = 512
    const val MAX_ABSTRACT_CHARS = 1200
    const val MAX_KEYWORDS = 12
    const val MAX_KEYWORD_CHARS = 48

    /** Immutable per-page result returned by [parsePage] and [merge]. */
    data class PageSummary(val abstractText: String, val keywords: List<String>) {
        fun toNoteMeta(): NoteMeta = NoteMeta(
            abstractText = abstractText.take(VlmAbstract.MAX_ABSTRACT_CHARS).trim(),
            keywords = keywords.take(VlmAbstract.MAX_KEYWORDS).map { it.take(VlmAbstract.MAX_KEYWORD_CHARS) },
        ).normalized()
    }

    fun promptFor(pageIndex: Int, pageCount: Int, outputLanguage: String = "English"): String =
        """Read page ${pageIndex + 1} of $pageCount of a handwritten note and return ONLY one flat JSON object with exactly two keys:
- "abstract": one or two concise plain-text sentences describing what this page contains. No markdown, no commentary, max 200 characters.
- "keywords": an array of up to 6 short topical keywords or phrases (no hashtags, no duplicates, max 32 characters each).
Ignore drawings and doodles unless they are central content. Write the "abstract" and every keyword in the app interface language: $outputLanguage, regardless of the language the note is written in; translate the content into $outputLanguage when needed. Keep mathematical notation and proper nouns intact when they have no standard translation. If the page is blank or unreadable, return {"abstract":"","keywords":[]}.
Output JSON only; no code fences or explanation.""".trimIndent()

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
