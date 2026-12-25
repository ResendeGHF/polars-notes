package com.xnotes.core.links

import kotlin.math.abs

/** A clickable hyperlink target stored in [com.xnotes.core.model.CanvasItem.link] or flow text. */
sealed interface LinkTarget {
    /** An external website or mail address opened by the system. */
    data class Url(val url: String) : LinkTarget

    /** A point on a page of the current document, in page-space content pixels. */
    data class Point(val page: Int, val x: Double, val y: Double) : LinkTarget
}

/**
 * Encodes and decodes the two clickable hyperlink targets: ordinary web/mail URLs (stored as
 * plain text for backward compatibility) and in-document coordinates under a private
 * `xnotes-doc://point` scheme. This is the second link family, separate from note-to-note
 * [com.xnotes.core.model.NoteLinkItem] cards and graph edges.
 */
object DocLink {
    const val POINT_SCHEME = "xnotes-doc://point"

    fun point(page: Int, x: Double, y: Double): String =
        "$POINT_SCHEME?page=$page&x=${fmt(x)}&y=${fmt(y)}"

    fun parse(raw: String?): LinkTarget? {
        val s = raw?.trim().orEmpty()
        if (s.isEmpty()) return null
        if (s.startsWith(POINT_SCHEME, ignoreCase = true)) {
            val query = s.substringAfter('?', "")
            var page: Int? = null
            var x: Double? = null
            var y: Double? = null
            for (part in query.split('&')) {
                val key = part.substringBefore('=', "")
                val value = part.substringAfter('=', "")
                when (key) {
                    "page" -> page = value.toIntOrNull()
                    "x" -> x = value.toDoubleOrNull()
                    "y" -> y = value.toDoubleOrNull()
                }
            }
            val p = page
            val px = x
            val py = y
            if (p != null && p >= 0 && px != null && py != null && px.isFinite() && py.isFinite()) {
                return LinkTarget.Point(p, px, py)
            }
            return null
        }
        if (s.startsWith("http://", ignoreCase = true) ||
            s.startsWith("https://", ignoreCase = true) ||
            s.startsWith("mailto:", ignoreCase = true)
        ) return LinkTarget.Url(s)
        return null
    }

    fun pointOf(raw: String?): LinkTarget.Point? = parse(raw) as? LinkTarget.Point

    fun isPoint(raw: String?): Boolean = pointOf(raw) != null

    /** A compact human-readable target for flow-text fallback insertion or summaries. */
    fun shortLabel(raw: String?): String = when (val t = parse(raw)) {
        is LinkTarget.Point -> "Location (page ${t.page + 1})"
        is LinkTarget.Url -> t.url
        null -> raw.orEmpty()
    }

    /**
     * Turn typed website text into an absolute address that [parse] accepts: a missing
     * `https://` is added, a bare e-mail address becomes `mailto:`, and anything that
     * is not a web/mail address returns null instead of silently doing nothing on tap.
     */
    fun normalizeWeb(raw: String): String? {
        val s = raw.trim()
        if (s.isEmpty() || s.any { it.isWhitespace() }) return null
        if (s.startsWith("http://", ignoreCase = true) ||
            s.startsWith("https://", ignoreCase = true) ||
            s.startsWith("mailto:", ignoreCase = true)
        ) return s
        if (s.contains(':')) return null
        if (!s.contains('/') && s.contains('@') && s.substringAfterLast('@').contains('.')) return "mailto:$s"
        if (s.startsWith("www.") || s.contains('.')) return "https://$s"
        return null
    }

    private fun fmt(v: Double): String {
        val r = Math.round(v * 100.0) / 100.0
        val n = if (abs(r) < 1e-9) 0.0 else r
        return if (n == n.toLong().toDouble()) n.toLong().toString() else n.toString()
    }
}
