package com.xnotes.platform

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Typeface
import com.xnotes.core.model.LeanSyntax
import com.xnotes.core.model.LeanTokenKind
import java.io.ByteArrayOutputStream

/**
 * Renders a Lean infoview goal state or syntax-highlighted proof snippet to a PNG card for
 * insertion into the note as a stylus-annotatable image. Bounded in width/height/lines so a large
 * file can never allocate an enormous bitmap.
 */
object LeanSnapshotPainter {
    private const val MAX_W = 1400
    private const val MAX_H = 2400
    private const val MAX_LINES = 64

    fun png(title: String, text: String, kind: String = "goal"): ByteArray? {
        val cleanTitle = title.ifBlank { if (kind == "goal") "Lean 4 goal" else "Lean 4 proof" }.take(120)
        val lines = wrap(text.ifBlank { "(empty)" }.take(120_000), if (kind == "goal") 86 else 88)
        val fontPx = 22f
        val lineH = 30f
        val pad = 26f
        val titlePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.rgb(126, 186, 255)
            textSize = 24f
            typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD)
        }
        val subPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.rgb(142, 152, 170)
            textSize = 17f
            typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.NORMAL)
        }
        val mono = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            textSize = fontPx
            typeface = Typeface.create(Typeface.MONOSPACE, Typeface.NORMAL)
        }
        val titleW = titlePaint.measureText(cleanTitle)
        val codeW = lines.maxOfOrNull { mono.measureText(it) } ?: 120f
        val width = (maxOf(titleW, codeW) + pad * 2f + 14f).toInt().coerceIn(260, MAX_W)
        val headerH = 86f
        val height = (headerH + lines.size * lineH + pad * 2f).toInt().coerceIn(140, MAX_H)
        val bmp = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bmp)
        canvas.drawColor(Color.rgb(20, 24, 32))
        // Header accent bar and divider.
        val accent = Paint().apply { color = Color.rgb(86, 156, 244) }
        canvas.drawRect(0f, 0f, 7f, headerH, accent)
        val divider = Paint().apply { color = Color.rgb(48, 56, 72) }
        canvas.drawRect(0f, headerH - 1f, width.toFloat(), headerH, divider)
        canvas.drawText(cleanTitle, pad, 36f, titlePaint)
        val kindLabel = when (kind) {
            "goal" -> "Lean 4 Infoview · goal state"
            "proof" -> "Lean 4 · proof snippet"
            else -> "Lean 4 · snapshot"
        }
        canvas.drawText(kindLabel, pad, 64f, subPaint)
        val regular = Color.rgb(226, 232, 240)
        val keyword = Color.rgb(198, 148, 255)
        val tactic = Color.rgb(121, 214, 166)
        val comment = Color.rgb(124, 136, 156)
        val string = Color.rgb(244, 190, 112)
        val number = Color.rgb(246, 143, 143)
        val operator = Color.rgb(122, 190, 255)
        var y = headerH + pad + fontPx
        val textLines = lines.take(MAX_LINES)
        val spans = if (kind == "goal") emptyList() else LeanSyntax.spans(text)
        // Keep syntax spans aligned with original text; wrapped lines map via running offset.
        var offset = 0
        val originalLines = text.split('\n')
        for ((index, line) in textLines.withIndex()) {
            var x = pad
            if (kind == "goal") {
                mono.color = regular
                canvas.drawText(line, x, y, mono)
            } else {
                val orig = originalLines.getOrNull(index) ?: line
                val lineStart = offset
                var cursor = 0
                while (cursor < line.length) {
                    val localEnd = (cursor + (line.length - cursor)).coerceAtMost(line.length)
                    // Find next syntax span boundary inside the original line.
                    val absPos = lineStart + cursor
                    val span = spans.firstOrNull { absPos >= it.start && absPos < it.end }
                    val endAbs = span?.end?.minus(lineStart)?.coerceAtMost(line.length) ?: line.length
                    val end = endAbs.coerceIn(cursor + 1, line.length)
                    val chunk = line.substring(cursor, end)
                    mono.color = when (span?.kind) {
                        LeanTokenKind.KEYWORD -> keyword
                        LeanTokenKind.TACTIC -> tactic
                        LeanTokenKind.COMMENT -> comment
                        LeanTokenKind.STRING -> string
                        LeanTokenKind.NUMBER -> number
                        LeanTokenKind.OPERATOR -> operator
                        null -> regular
                    }
                    canvas.drawText(chunk, x, y, mono)
                    x += mono.measureText(chunk)
                    cursor = end
                }
                offset = lineStart + orig.length + 1
            }
            y += lineH
        }
        val out = ByteArrayOutputStream()
        val ok = bmp.compress(Bitmap.CompressFormat.PNG, 100, out)
        bmp.recycle()
        return if (ok) out.toByteArray() else null
    }

    private fun wrap(text: String, maxCols: Int): List<String> {
        val out = ArrayList<String>()
        for (raw in text.replace("\r\n", "\n").replace('\r', '\n').split('\n')) {
            if (out.size >= MAX_LINES) break
            if (raw.length <= maxCols) {
                out.add(raw)
            } else {
                var i = 0
                while (i < raw.length && out.size < MAX_LINES) {
                    var end = minOf(raw.length, i + maxCols)
                    if (end < raw.length) {
                        val space = raw.lastIndexOf(' ', end)
                        if (space > i + maxCols / 2) end = space + 1
                    }
                    val chunk = raw.substring(i, end).trimEnd()
                    out.add(if (out.isNotEmpty() && i == 0) chunk else if (i > 0) "    $chunk" else chunk)
                    i = end
                }
            }
        }
        if (out.isEmpty()) out.add("")
        return out
    }
}
