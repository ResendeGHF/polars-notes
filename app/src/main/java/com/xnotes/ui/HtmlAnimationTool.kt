package com.xnotes.ui

/**
 * Pure validation/normalization for the LLM-facing interactive HTML animation API. The actual
 * insertion reuses the same bounded [com.xnotes.core.model.HtmlPageAssets] import and sandboxed
 * HTML page host as the toolbar's "Interactive HTML page" button.
 */
internal object HtmlAnimationTool {
    /** Chat-produced animations are bounded well below the importer's archive cap. */
    const val MAX_BYTES = 512 * 1024
    const val MAX_TITLE_CHARS = 80

    /** Strip optional markdown fences and outer whitespace that models sometimes wrap around html. */
    fun normalizeSource(raw: String): String {
        var s = raw.trim()
        if (s.startsWith("```")) {
            val firstNl = s.indexOf('\n')
            val lastFence = s.lastIndexOf("```")
            if (firstNl >= 0 && lastFence > firstNl) {
                s = s.substring(firstNl + 1, lastFence).trim()
            }
        }
        return s
    }

    fun cleanTitle(raw: String?): String {
        val cleaned = raw?.replace(Regex("\\s+"), " ")?.trim().orEmpty()
        return cleaned.take(MAX_TITLE_CHARS).ifEmpty { "HTML Animation" }
    }

    fun fileName(title: String): String {
        val base = cleanTitle(title)
            .replace(Regex("[\\\\/:*?\"<>|\\p{Cntrl}]"), "")
            .replace(Regex("\\s+"), "_")
            .trim('_', '.')
            .take(60)
            .ifEmpty { "animation" }
        return if (base.endsWith(".html", ignoreCase = true)) base else "$base.html"
    }

    fun validate(source: String): String? {
        if (source.isBlank()) return "Missing html"
        if (!source.contains('<') || !source.contains('>')) return "HTML source must contain HTML markup"
        if (source.toByteArray(Charsets.UTF_8).size > MAX_BYTES) {
            return "HTML animation is too large (max ${MAX_BYTES / 1024} KB); keep CSS/JS inline and compact"
        }
        return null
    }
}

/** Result returned by the Editor when the LLM inserts an interactive HTML animation page. */
internal data class HtmlAnimationInsertResult(
    val ok: Boolean,
    val pageNumber: Int = 0,
    val title: String = "",
    val file: String = "",
    val bytes: Int = 0,
    val error: String? = null,
)
