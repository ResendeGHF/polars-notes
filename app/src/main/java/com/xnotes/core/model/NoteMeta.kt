package com.xnotes.core.model

/**
 * User-authored metadata for a file, kept in its folder's hidden `.xnote/metadata.json`
 * sidecar alongside colours and pins so it travels with the notes and syncs entry by entry.
 */
data class NoteMeta(
    /** A free-form summary of what is in the note; shown in Preview and Info. */
    val abstractText: String = "",
    /** User keywords, matched by the explorer search; shown just below the abstract. */
    val keywords: List<String> = emptyList(),
    /** File-level TODOs attached to this note's metadata (never mixed into the note body). */
    val todos: List<com.xnotes.core.tasks.TaskRecord> = emptyList(),
) {
    val isEmpty: Boolean get() = abstractText.isBlank() && keywords.isEmpty() && todos.isEmpty()

    /** Canonical form for storage: trimmed, bounded, de-duplicated keywords, empty entries dropped. */
    fun normalized(): NoteMeta {
        val seen = HashSet<String>()
        val clean = ArrayList<String>(minOf(keywords.size, MAX_KEYWORDS))
        for (raw in keywords) {
            if (clean.size >= MAX_KEYWORDS) break
            var k = raw.trim()
            if (k.isEmpty()) continue
            if (k.length > MAX_KEYWORD_CHARS) k = k.substring(0, MAX_KEYWORD_CHARS).trimEnd()
            if (k.isEmpty()) continue
            if (seen.add(k.lowercase())) clean += k
        }
        val summary = abstractText.trim().let { if (it.length > MAX_ABSTRACT_CHARS) it.substring(0, MAX_ABSTRACT_CHARS).trimEnd() else it }
        val todoList = todos.map { it.normalized() }.distinctBy { it.id }.take(MAX_TODOS)
        return NoteMeta(summary, clean, todoList)
    }

    companion object {
        const val MAX_ABSTRACT_CHARS = 4000
        const val MAX_KEYWORDS = 32
        const val MAX_KEYWORD_CHARS = 64
        const val MAX_TODOS = 2_000
        val EMPTY = NoteMeta()

        /** Splits the keyword field's text on commas, semicolons or new lines. */
        fun keywordsFromInput(text: String): List<String> =
            normalizeKeywords(text.split(',', ';', '\n', '\r'))

        /** Formats stored keywords back into the editable field. */
        fun keywordsToInput(keywords: List<String>): String = keywords.joinToString(", ")

        private fun normalizeKeywords(raw: List<String>): List<String> {
            val seen = HashSet<String>()
            val out = ArrayList<String>(minOf(raw.size, MAX_KEYWORDS))
            for (entry in raw) {
                if (out.size >= MAX_KEYWORDS) break
                var k = entry.trim()
                if (k.isEmpty()) continue
                if (k.length > MAX_KEYWORD_CHARS) k = k.substring(0, MAX_KEYWORD_CHARS).trimEnd()
                if (k.isEmpty()) continue
                if (seen.add(k.lowercase())) out += k
            }
            return out
        }
    }
}
