package com.xnotes.core.text

import com.xnotes.core.model.Rgba
import com.xnotes.core.model.Stroke

/**
 * Plain-text handling for handwriting inside editable table cells.
 *
 * Table cells hold simple values — mostly integers, decimals, fractions and complex
 * numbers, sometimes words — never typeset mathematics. Recognition therefore never
 * produces Markdown or LaTeX: candidates are cleaned to plain text and a plausible
 * numeric reading is preferred over a letter lookalike (a drawn 1 over "l", a 0 over
 * "O", and so on).
 */
object TableCellInk {

    /**
     * The ink colour a converted cell's text should take: the colour carrying the most ink in
     * that cell's strokes (by sample count), so a cell written in one colour reads that colour.
     * Null when there are no strokes to take a colour from.
     */
    fun colorFor(strokes: List<Stroke>): Rgba? {
        if (strokes.isEmpty()) return null
        val weights = LinkedHashMap<Rgba, Int>()
        for (s in strokes) {
            val c = s.config.rgba
            weights[c] = (weights[c] ?: 0) + s.sampleCount.coerceAtLeast(1)
        }
        var best: Rgba? = null
        var bestWeight = -1
        for ((color, weight) in weights) {
            if (weight > bestWeight) {
                best = color
                bestWeight = weight
            }
        }
        return best
    }

    private val FRAC = Regex("""\\(?:d|t|c)?frac\s*\{([^{}]*)\}\s*\{([^{}]*)\}""")
    private val TEXT_WRAPPER = Regex(
        """\\(?:mathrm|mathbf|mathit|mathsf|mathtt|textrm|textbf|textnormal|operatorname|text|mathnormal|boldsymbol|bm)\s*\{([^{}]*)\}""",
    )
    private val COMMAND = Regex("""\\[A-Za-z]+\s*""")
    private val COMMAND_SPACE = Regex("""\\[,;:! ]""")
    private val SPACES = Regex("""\s+""")
    private val UNSIGNED_DECIMAL = Regex("""^(?:\d+(?:[.,]\d+)?|[.,]\d+)$""")

    /**
     * Turn a raw recognizer result into a single plain-text cell value: unwrap simple
     * LaTeX wrappers/fractions (for any recognizer that emits them), drop Markdown
     * markers and LaTeX escapes, normalize dashes and collapse whitespace.
     */
    fun plainText(raw: String): String {
        var t = raw.trim()
        if (t.isEmpty()) return ""
        // Fractions before generic wrappers: \frac{1}{2} becomes 1/2, never LaTeX.
        repeat(6) {
            val next = FRAC.replace(t) { m -> "${m.groupValues[1]}/${m.groupValues[2]}" }
            if (next == t) return@repeat
            t = next
        }
        repeat(6) {
            val next = TEXT_WRAPPER.replace(t) { m -> m.groupValues[1] }
            if (next == t) return@repeat
            t = next
        }
        t = t.replace("\\left", "").replace("\\right", "")
        t = t.replace("\\cdot", "*").replace("\\times", "*").replace("\\div", "/")
        t = t.replace("\\pm", "+-").replace("\\mp", "-+")
        t = COMMAND.replace(t, "")
        t = COMMAND_SPACE.replace(t, " ")
        t = t.replace("\\", "")
        // Markdown/math delimiters and braces are syntax, not cell text.
        t = t.replace("$", " ").replace("`", "").replace("**", "").replace("__", "")
        t = t.replace("{", "").replace("}", "")
        t = t.replace('\u00A0', ' ').replace('\n', ' ').replace('\r', ' ').replace('\t', ' ')
        t = t.replace('\u2212', '-').replace('\u2013', '-').replace('\u2014', '-')
        return SPACES.replace(t, " ").trim()
    }

    /** True for the simple number forms a cell can hold: integer, decimal, %, fraction, complex. */
    fun isNumericCell(raw: String): Boolean {
        val compact = compactNumber(raw)
        if (compact.isEmpty()) return false
        val body = if (compact.endsWith("%")) compact.dropLast(1) else compact
        if (body.isEmpty()) return false
        return when {
            isRealToken(body) -> true
            isImagToken(body) -> true
            else -> {
                var complex = false
                for (i in 1 until body.length) {
                    val c = body[i]
                    if ((c == '+' || c == '-') && isRealToken(body.substring(0, i)) &&
                        isImagToken(body.substring(i))
                    ) {
                        complex = true
                        break
                    }
                }
                complex
            }
        }
    }

    /**
     * Pick the cell value from a recognizer's ranked candidates. Numeric readings win
     * over letter lookalikes; a digit-bearing candidate wins over a bare imaginary "i".
     * A lone tall narrow stroke whose candidates are all the vertical-line lookalikes
     * becomes "1".
     */
    fun selectPlain(candidates: List<String>, strokes: List<Stroke>): String {
        val cleaned = candidates.map(::plainText).filter { it.isNotBlank() }
        val numeric = cleaned.filter { isNumericCell(it) }
        if (numeric.isNotEmpty()) {
            val withDigit = numeric.firstOrNull { s -> s.any { it.isDigit() } }
            if (withDigit != null) return compactNumber(withDigit)
            if (!looksLikeDigitOne(strokes)) return numeric.first()
        }
        val top = cleaned.firstOrNull().orEmpty()
        if (looksLikeDigitOne(strokes) && (top.isEmpty() || top.length == 1 && top[0] in "1lI|i")) return "1"
        return top
    }

    private fun compactNumber(raw: String): String {
        var s = raw.trim()
        s = Regex("""\s*([+\-/*])\s*""").replace(s, "$1")
        s = Regex("""\s+i$""").replace(s, "i")
        s = Regex("""\s+%$""").replace(s, "%")
        return s
    }

    private fun isRealToken(t: String): Boolean {
        var s = t.trim()
        if (s.isEmpty()) return false
        if (s.startsWith("+") || s.startsWith("-")) s = s.substring(1)
        if (s.isEmpty()) return false
        val slash = s.indexOf('/')
        if (slash >= 0) {
            if (slash == s.lastIndexOf('/')) {
                val num = s.substring(0, slash)
                var den = s.substring(slash + 1)
                if (den.startsWith("+") || den.startsWith("-")) den = den.substring(1)
                return UNSIGNED_DECIMAL.matches(num) && UNSIGNED_DECIMAL.matches(den)
            }
            return false
        }
        return UNSIGNED_DECIMAL.matches(s)
    }

    private fun isImagToken(t: String): Boolean {
        var s = t.trim()
        if (s.isEmpty()) return false
        if (s.startsWith("+") || s.startsWith("-")) s = s.substring(1)
        if (s.isEmpty() || !s.endsWith("i")) return false
        s = s.dropLast(1)
        if (s.endsWith("*")) s = s.dropLast(1)
        return s.isEmpty() || isRealToken(s)
    }

    /**
     * A narrow tall glyph collection is almost certainly the digit 1 rather than a
     * letter l/I. A separate dot above the stem marks a handwritten i, not a 1.
     */
    private fun looksLikeDigitOne(strokes: List<Stroke>): Boolean {
        val live = strokes.filter { it.sampleCount > 0 }
        if (live.isEmpty()) return false
        var box = live.first().bounds()
        for (i in 1 until live.size) box = box.union(live[i].bounds())
        if (!box.h.isFinite() || !box.w.isFinite() || box.h < 8.0) return false
        if (box.h < box.w * 2.2) return false
        if (live.size >= 2) {
            val stem = live.maxByOrNull { it.bounds().h } ?: return false
            val stemTop = stem.bounds().top
            val hasDot = live.any { s ->
                if (s === stem) return@any false
                val b = s.bounds()
                b.h <= box.h * 0.32 && b.bottom <= stemTop + box.h * 0.05 && b.center.y < box.top + box.h * 0.35
            }
            if (hasDot) return false
        }
        return true
    }
}
