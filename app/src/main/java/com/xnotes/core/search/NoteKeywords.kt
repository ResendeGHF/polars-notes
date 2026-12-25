package com.xnotes.core.search

import com.xnotes.core.util.DocumentKind
import java.util.Locale

/**
 * Canonicalization shared by the keyword index and its queries. Terms are lowercase
 * (locale-independent), keywords are matched as substrings, and grams are Unicode
 * code-point trigrams so non-BMP characters stay intact.
 */
object NoteKeywords {
    private const val SEPARATOR = '\u001F'

    /** Lowercase, trimmed form used as the index key for names and keywords. */
    fun normalize(raw: String): String = raw.trim().lowercase(Locale.ROOT)

    /** Distinct lowercase whitespace-separated query tokens. */
    fun tokens(query: String): List<String> {
        val trimmed = query.trim()
        if (trimmed.isEmpty()) return emptyList()
        return trimmed.split(WHITESPACE).map(::normalize).filter { it.isNotEmpty() }.distinct()
    }

    /** Display name as the explorer searches it (without the document suffix). */
    fun displayName(fileName: String): String = DocumentKind.stripSuffix(fileName)

    /**
     * Every normalized search term for one document: its display name plus each keyword.
     * Duplicate values (a keyword matching the name, or a repeated keyword) collapse so
     * each posting is stored once.
     */
    fun termsFor(fileName: String, keywords: List<String>): Set<String> {
        val out = LinkedHashSet<String>(keywords.size + 1)
        normalize(displayName(fileName)).takeIf { it.isNotEmpty() }?.let(out::add)
        for (keyword in keywords) normalize(keyword).takeIf { it.isNotEmpty() }?.let(out::add)
        return out
    }

    /** Distinct Unicode code-point trigrams of [term], empty when it is shorter than three code points. */
    fun grams(term: String): List<String> {
        val cps = term.codePoints().toArray()
        if (cps.size < 3) return emptyList()
        val out = LinkedHashSet<String>(cps.size - 2)
        for (i in 0..cps.size - 3) {
            val g = StringBuilder(3)
                .appendCodePoint(cps[i])
                .appendCodePoint(cps[i + 1])
                .appendCodePoint(cps[i + 2])
                .toString()
            out.add(g)
        }
        return out.toList()
    }

    /** Compact stored form of a keyword list for the index row. */
    fun encodeKeywords(keywords: List<String>): String = keywords.joinToString(SEPARATOR.toString())

    /** Inverse of [encodeKeywords]; empty input is an empty list. */
    fun decodeKeywords(raw: String): List<String> =
        if (raw.isEmpty()) emptyList() else raw.split(SEPARATOR).filter { it.isNotEmpty() }

    private val WHITESPACE = Regex("\\s+")
}
