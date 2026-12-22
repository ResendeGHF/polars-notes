package com.xnotes.core.search

import com.xnotes.core.model.NoteMeta

/**
 * Explorer search matching: the file's display name, or its user keywords.
 *
 * A multi-word query matches when every word appears in a keyword (or in the display name),
 * so "math physics" finds a note keyworded "math" and "physics". Case-insensitive.
 */
object NoteSearch {
    fun matches(name: String, meta: NoteMeta, query: String): Boolean {
        val needle = query.trim()
        if (needle.isEmpty()) return false
        if (name.contains(needle, ignoreCase = true)) return true
        val tokens = needle.split(Regex("\\s+")).filter { it.isNotEmpty() }
        if (tokens.isEmpty()) return false
        return tokens.all { token ->
            name.contains(token, ignoreCase = true) || meta.keywords.any { it.contains(token, ignoreCase = true) }
        }
    }
}
