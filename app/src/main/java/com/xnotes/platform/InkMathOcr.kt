package com.xnotes.platform

import com.xnotes.core.model.Stroke
import com.xnotes.core.text.InkMath

/**
 * Handwritten maths to LaTeX from parts already in the project: [InkMath] reads the
 * layout off the ink's own geometry, [HandwritingOcr] (the same on-device models as
 * Convert to text, shared per [tag]) reads each run, and [com.xnotes.core.text.PlainMath]
 * turns that text into LaTeX. Nothing is downloaded for this feature itself, so there
 * is no add-on to 404: it works offline wherever handwriting recognition does.
 *
 * Blocks on the ML Kit calls; call off the main thread.
 */
object InkMathOcr {

    /** Recognize [strokes] as LaTeX, or "" when nothing could be read. */
    fun recognize(strokes: List<Stroke>, tag: String): String {
        if (strokes.none { it.sampleCount > 0 }) return ""
        return InkMath.render(InkMath.structure(strokes)) { part ->
            if (part.isEmpty()) "" else HandwritingOcr.recognize(part, tag)
        }
    }

    /**
     * Recognize table-cell [strokes] as plain text — never LaTeX or Markdown. A stacked
     * fraction is split around its bar and joined as `numerator/denominator`; everything
     * else goes to ML Kit in one call so decimals, complex numbers and words keep their
     * natural shape. The formula model is deliberately not used here: it is slow and
     * produces typeset symbols for simple cell values.
     */
    fun recognizePlainText(strokes: List<Stroke>, tag: String): String {
        val live = strokes.filter { it.sampleCount > 0 }
        if (live.isEmpty()) return ""
        val fraction = com.xnotes.core.text.InkMath.fractionParts(live)
        if (fraction != null) {
            val num = recognizePlainRun(fraction.first, tag)
            val den = recognizePlainRun(fraction.second, tag)
            if (num.isNotBlank() && den.isNotBlank()) return "$num/$den"
        }
        return recognizePlainRun(live, tag)
    }

    private fun recognizePlainRun(strokes: List<Stroke>, tag: String): String {
        if (strokes.isEmpty()) return ""
        val candidates = HandwritingOcr.recognizeCandidates(strokes, tag)
        return com.xnotes.core.text.TableCellInk.selectPlain(candidates, strokes)
    }
}
