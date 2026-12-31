package com.xnotes.platform

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import com.xnotes.core.geometry.Pt
import com.xnotes.core.geometry.Rect
import com.xnotes.core.model.HtmlExportMode
import com.xnotes.core.model.HtmlPageLayout
import com.xnotes.core.model.Page
import com.xnotes.core.model.Rgba
import com.xnotes.core.pal.FillRule
import com.xnotes.core.pal.FontFace
import com.xnotes.core.pal.FontSpec
import com.xnotes.core.pal.Pen
import com.xnotes.core.pal.Renderer
import com.xnotes.core.pal.TextFlags
import kotlin.math.max

data class HtmlPageColors(
    val header: Rgba,
    val body: Rgba,
    val card: Rgba,
    val text: Rgba,
    val dim: Rgba,
    val accent: Rgba,
    val border: Rgba,
) {
    companion object {
        /** Neutral, contrasted colours for a document rendered outside the live app theme (PDF export). */
        fun forPaper(paper: Rgba): HtmlPageColors {
            val dark = (0.299 * paper.r + 0.587 * paper.g + 0.114 * paper.b) < 128.0
            return if (dark) HtmlPageColors(
                header = Rgba(30, 32, 38, 255),
                body = Rgba(22, 24, 29, 255),
                card = Rgba(42, 45, 54, 255),
                text = Rgba(236, 238, 242, 255),
                dim = Rgba(166, 172, 184, 255),
                accent = Rgba(100, 170, 255, 255),
                border = Rgba(92, 98, 112, 255),
            ) else HtmlPageColors(
                header = Rgba(242, 244, 248, 255),
                body = Rgba(255, 255, 255, 255),
                card = Rgba(250, 251, 253, 255),
                text = Rgba(28, 32, 40, 255),
                dim = Rgba(104, 112, 126, 255),
                accent = Rgba(42, 110, 220, 255),
                border = Rgba(198, 204, 214, 255),
            )
        }
    }
}

/**
 * Shared page-space painter for interactive HTML pages. It paints the host header and either the
 * last captured snapshot (fitted into the body) or a clean placeholder card with the title/source.
 * Used by the paged canvas, thumbnails, exports and PDF output so every surface agrees.
 */
object HtmlPagePainter {

    fun paint(
        page: Page,
        r: Renderer,
        colors: HtmlPageColors,
        dpi: Int = 150,
        mode: HtmlExportMode = HtmlExportMode.IMAGE,
        status: String? = null,
        snapshotOverride: Bitmap? = null,
    ) {
        val html = page.htmlPage ?: return
        if (page.width <= 0.0 || page.height <= 0.0) return
        val header = HtmlPageLayout.headerRect(page)
        val body = HtmlPageLayout.bodyRect(page)
        val unit = if (dpi <= 0) 150.0 else dpi.toDouble()
        r.save()
        r.clipRect(Rect(0.0, 0.0, page.width, page.height))
        r.fillRect(header, colors.header)
        val barW = max(3.0, header.h * 0.065)
        r.fillRect(Rect(header.x, header.y, barW, header.h), colors.accent)
        val titlePx = (header.h * 0.34).coerceAtLeast(8.0)
        val titleFont = FontSpec(titlePx * 72.0 / unit, FontFace.SANS, bold = true)
        val pad = max(8.0, header.h * 0.28)
        val titleAvail = (header.w - pad * 2.0 - (if (status != null) header.w * 0.22 else 0.0)).coerceAtLeast(20.0)
        val title = fitText(r, html.title.ifBlank { "Interactive page" }, titleFont, titleAvail)
        val titleBaseline = header.y + header.h * 0.63
        r.drawTextRun(title, header.x + pad + barW, titleBaseline, titleFont, colors.text)
        if (!status.isNullOrBlank()) {
            val statusPx = (header.h * 0.24).coerceIn(6.5, 14.0)
            val statusFont = FontSpec(statusPx * 72.0 / unit, FontFace.SANS, bold = true)
            val text = status.uppercase()
            val sw = r.textWidth(text, statusFont)
            val sx = (header.right - pad - sw).coerceAtLeast(header.x + header.w * 0.45)
            r.drawTextRun(text, sx, titleBaseline, statusFont, colors.dim)
        }
        r.fillRect(body, colors.body)
        var painted = false
        val override = if (mode == HtmlExportMode.IMAGE) snapshotOverride?.takeIf { !it.isRecycled } else null
        if (override != null && override.width > 0 && override.height > 0) {
            val fit = HtmlPageLayout.fit(override.width, override.height, body)
            val surface = AndroidRasterSurface(override)
            runCatching { r.drawRaster(surface, fit) }
            painted = true
        } else {
            val snapshot = if (mode == HtmlExportMode.IMAGE) html.snapshotFile?.takeIf { it.isFile } else null
            if (snapshot != null) {
                val bmp = runCatching { BitmapFactory.decodeFile(snapshot.path) }.getOrNull()
                if (bmp != null) {
                    val fit = HtmlPageLayout.fit(bmp.width, bmp.height, body)
                    val surface = AndroidRasterSurface(bmp)
                    runCatching { r.drawRaster(surface, fit) }
                    runCatching { bmp.recycle() }
                    painted = true
                }
            }
        }
        if (!painted) paintPlaceholder(page, r, body, colors, unit, html.sourceUrl)
        r.strokeRect(Rect(0.0, 0.0, page.width, page.height), Pen(colors.border, max(1.0, page.width * 0.001), cosmetic = false))
        r.restore()
    }

    private fun paintPlaceholder(page: Page, r: Renderer, body: Rect, colors: HtmlPageColors, unit: Double, sourceUrl: String?) {
        val cardW = (body.w * 0.82).coerceAtMost(620.0).coerceAtLeast(minOf(body.w - 16.0, 120.0))
        val cardH = (body.h * 0.44).coerceAtMost(380.0).coerceAtLeast(minOf(body.h - 16.0, 120.0))
        val card = Rect(body.centerX - cardW / 2.0, body.centerY - cardH / 2.0, cardW, cardH)
        val radius = minOf(card.w, card.h) * 0.075
        r.save()
        r.clipRect(body)
        r.fillPolygon(roundRect(card, radius), colors.card, FillRule.NONZERO)
        r.strokePolygon(roundRect(card, radius), Pen(colors.border, max(1.0, page.width * 0.0015), cosmetic = false))
        val iconR = (minOf(card.w, card.h) * 0.15).coerceIn(14.0, 46.0)
        val ic = Pt(card.centerX, card.top + card.h * 0.34)
        r.fillCircle(ic, iconR, colors.accent.withAlpha(38))
        val tri = iconR * 0.42
        r.fillPolygon(
            listOf(Pt(ic.x - tri * 0.45, ic.y - tri), Pt(ic.x + tri * 0.75, ic.y), Pt(ic.x - tri * 0.45, ic.y + tri)),
            colors.accent,
            FillRule.NONZERO,
        )
        val titlePx = (card.h * 0.125).coerceIn(10.0, 26.0)
        val titleFont = FontSpec(titlePx * 72.0 / unit, FontFace.SANS, bold = true)
        val title = fitText(r, page.htmlPage?.title?.ifBlank { "Interactive page" } ?: "Interactive page", titleFont, card.w - radius * 2.0)
        val tw = r.textWidth(title, titleFont)
        val ty = card.top + card.h * 0.61
        r.drawTextRun(title, card.centerX - tw / 2.0, ty, titleFont, colors.text)
        val subPx = (card.h * 0.085).coerceIn(8.0, 18.0)
        val subFont = FontSpec(subPx * 72.0 / unit, FontFace.SANS)
        val sub = fitText(
            r,
            sourceUrl?.takeIf { it.isNotBlank() } ?: "Interactive HTML page",
            subFont,
            card.w - radius * 2.0,
        )
        val sw = r.textWidth(sub, subFont)
        r.drawTextRun(sub, card.centerX - sw / 2.0, ty + subPx * 1.65, subFont, colors.dim)
        r.restore()
    }

    private fun fitText(r: Renderer, text: String, font: FontSpec, maxWidth: Double): String {
        if (maxWidth <= 0.0 || text.isEmpty()) return text
        if (r.textWidth(text, font) <= maxWidth) return text
        val ellipsis = "…"
        var lo = 0
        var hi = text.length
        while (lo < hi) {
            val mid = (lo + hi + 1) / 2
            val candidate = text.substring(0, mid).trimEnd() + ellipsis
            if (r.textWidth(candidate, font) <= maxWidth) lo = mid else hi = mid - 1
        }
        return if (lo <= 0) ellipsis else text.substring(0, lo).trimEnd() + ellipsis
    }

    private fun roundRect(rect: Rect, radius: Double): List<Pt> {
        val r = radius.coerceIn(0.0, minOf(rect.w, rect.h) / 2.0)
        if (r <= 0.0) return listOf(rect.topLeft, Pt(rect.right, rect.top), Pt(rect.right, rect.bottom), Pt(rect.left, rect.bottom))
        val k = r * 0.5522847498
        val out = ArrayList<Pt>(16)
        // Top-left round corner, clockwise.
        out += Pt(rect.left + r, rect.top)
        out += Pt(rect.right - r, rect.top)
        out += Pt(rect.right - r + k, rect.top)
        out += Pt(rect.right, rect.top + r - k)
        out += Pt(rect.right, rect.top + r)
        out += Pt(rect.right, rect.bottom - r)
        out += Pt(rect.right, rect.bottom - r + k)
        out += Pt(rect.right - r + k, rect.bottom)
        out += Pt(rect.right - r, rect.bottom)
        out += Pt(rect.left + r, rect.bottom)
        out += Pt(rect.left + r - k, rect.bottom)
        out += Pt(rect.left, rect.bottom - r + k)
        out += Pt(rect.left, rect.bottom - r)
        out += Pt(rect.left, rect.top + r)
        out += Pt(rect.left, rect.top + r - k)
        out += Pt(rect.left + r - k, rect.top)
        return out
    }
}
