package com.xnotes.ui

import com.xnotes.core.model.MermaidPng

/**
 * Pure validation/normalization for the LLM-facing Mermaid API. Rendering is done offline with
 * the same bundled Mermaid engine and sandboxed WebView host as the Mermaid code editor, then the
 * result is stored as a normal editable Mermaid-marked diagram image.
 */
internal object MermaidTool {
    const val MAX_SOURCE_CHARS = MermaidPng.MAX_SOURCE_CHARS

    /** Strip optional Markdown fences and surrounding whitespace models sometimes add. */
    fun normalizeSource(raw: String): String {
        var s = raw.trim()
        if (s.startsWith("```")) {
            val firstNl = s.indexOf('\n')
            val lastFence = s.lastIndexOf("```")
            if (firstNl >= 0 && lastFence > firstNl) {
                s = s.substring(firstNl + 1, lastFence).trim()
            }
        }
        return s.replace("\u0000", "").trim()
    }

    fun normalizeTheme(raw: String?): String = MermaidPng.normalizeTheme(raw)

    fun validate(source: String): String? {
        if (source.isBlank()) return "Missing Mermaid source"
        if (source.length > MAX_SOURCE_CHARS) {
            return "Mermaid source is too long (max $MAX_SOURCE_CHARS characters)"
        }
        return null
    }
}

/** Result returned by the Editor when the LLM renders/inserts a Mermaid diagram image. */
internal data class MermaidDiagramInsertResult(
    val ok: Boolean,
    val width: Int = 0,
    val height: Int = 0,
    val theme: String = MermaidPng.DEFAULT_THEME,
    val replaced: Boolean = false,
    val error: String? = null,
)
