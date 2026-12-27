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
     * Recognize table-cell [strokes] as plain text: a single run goes straight to ML Kit and keeps
     * its plain characters (only Unicode maths symbols are normalized), avoiding an unnecessary
     * plain -> LaTeX -> plain round trip that can change operators. Layered fractions/scripts still
     * use the structural layout before flattening.
     */
    fun recognizePlainText(strokes: List<Stroke>, tag: String): String {
        val live = strokes.filter { it.sampleCount > 0 }
        if (live.isEmpty()) return ""
        val node = InkMath.structure(live)
        if (node is InkMath.Node.Run) {
            return InkMath.normalizeUnicode(HandwritingOcr.recognize(node.strokes, tag)).trim()
        }
        return InkMath.render(node) { part ->
            if (part.isEmpty()) "" else HandwritingOcr.recognize(part, tag)
        }
    }
}
