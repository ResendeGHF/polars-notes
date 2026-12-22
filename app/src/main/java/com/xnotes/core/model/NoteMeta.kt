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
) {
    val isEmpty: Boolean get() = abstractText.isBlank() && keywords.isEmpty()

    /** Canonical form for storage: trimmed text, de-duplicated keywords, empty entries dropped. */
    fun normalized(): NoteMeta {
        val seen = HashSet<String>()
        val clean = ArrayList<String>(keywords.size)
        for (raw in keywords) {
            val k = raw.trim()
            if (k.isEmpty()) continue
            if (seen.add(k.lowercase())) clean += k
        }
        return NoteMeta(abstractText.trim(), clean)
    }

    companion object {
        val EMPTY = NoteMeta()

        /** Splits the keyword field's text on commas, semicolons or new lines. */
        fun keywordsFromInput(text: String): List<String> =
            normalizeKeywords(text.split(',', ';', '\n', '\r'))

        /** Formats stored keywords back into the editable field. */
        fun keywordsToInput(keywords: List<String>): String = keywords.joinToString(", ")

        private fun normalizeKeywords(raw: List<String>): List<String> {
            val seen = HashSet<String>()
            val out = ArrayList<String>(raw.size)
            for (entry in raw) {
                val k = entry.trim()
                if (k.isEmpty()) continue
                if (seen.add(k.lowercase())) out += k
            }
            return out
        }
    }
}
