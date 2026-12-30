package com.xnotes.platform

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.os.Build
import com.tom_roush.pdfbox.pdmodel.PDDocument
import com.tom_roush.pdfbox.pdmodel.PDPage
import com.tom_roush.pdfbox.pdmodel.PDPageContentStream
import com.tom_roush.pdfbox.pdmodel.common.PDMetadata
import com.tom_roush.pdfbox.pdmodel.common.PDRectangle
import com.tom_roush.pdfbox.pdmodel.graphics.image.LosslessFactory
import com.xnotes.paint.PaintEngine
import com.xnotes.paint.PaintExportCodec
import com.xnotes.paint.PaintExportFormat
import com.xnotes.paint.PaintExportMetadata
import com.xnotes.paint.PaintSignature
import com.xnotes.paint.SignaturePosition
import com.xnotes.paint.SignatureSize
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.time.Instant
import java.util.Calendar
import java.util.TimeZone
import kotlin.math.max

/**
 * Renders a finished pixel painting (visible artwork layers only, never grid or image references) into the
 * chosen image/PDF/SVG format, optionally drawing a stored ink signature and writing standard
 * metadata into the file. Share copies are written alone into cache/share for FileProvider.
 */
object PaintExporter {
    /** Longest exported image edge: memory-safe and still crisp for sharing/printing. */
    const val MAX_SIDE = 4096

    class Result(val file: File, val mime: String, val width: Int, val height: Int)

    fun exportToShareFile(
        context: Context,
        engine: PaintEngine,
        format: PaintExportFormat,
        metadata: PaintExportMetadata?,
        signature: PaintSignature?,
        position: SignaturePosition,
        size: SignatureSize,
        title: String,
    ): Result? {
        val rendered = engine.renderCompositeBitmap(MAX_SIDE, Color.TRANSPARENT) ?: return null
        val supportsAlpha = format == PaintExportFormat.PNG ||
            format == PaintExportFormat.WEBP_LOSSLESS ||
            format == PaintExportFormat.WEBP_LOSSY ||
            format == PaintExportFormat.SVG
        var bitmap = rendered
        try {
            if (!supportsAlpha) {
                val opaque = Bitmap.createBitmap(rendered.width, rendered.height, Bitmap.Config.ARGB_8888)
                val c = Canvas(opaque)
                c.drawColor(Color.WHITE)
                c.drawBitmap(rendered, 0f, 0f, null)
                bitmap = opaque
            }
            if (signature != null && !signature.isEmpty) {
                PaintSignatureRenderer.draw(Canvas(bitmap), bitmap.width, bitmap.height, signature, position, size)
            }
            val meta = metadata?.withSize(bitmap.width, bitmap.height)
            val dir = File(context.cacheDir, "share").apply { mkdirs() }
            val tmp = File.createTempFile("export", ".tmp", dir)
            try {
                if (!writeExportFile(bitmap, format, meta, tmp)) return null
                val file = File(dir, "${safeFileStem(title)}.${format.extension}")
                dir.listFiles()?.filter { it != tmp }?.forEach { it.delete() }
                if (!tmp.renameTo(file)) {
                    // Same-directory rename should succeed; copy as a fallback on odd storage.
                    tmp.inputStream().use { input -> file.outputStream().use { input.copyTo(it) } }
                }
                return Result(file, format.mime, bitmap.width, bitmap.height)
            } finally {
                if (tmp.exists()) tmp.delete()
            }
        } catch (_: Throwable) {
            return null
        } finally {
            if (bitmap !== rendered && !bitmap.isRecycled) bitmap.recycle()
            if (!rendered.isRecycled) rendered.recycle()
        }
    }

    /** Write [format] straight to [file], streaming compressed/row data instead of building full byte arrays. */
    private fun writeExportFile(bitmap: Bitmap, format: PaintExportFormat, meta: PaintExportMetadata?, file: File): Boolean {
        return try {
            val w = bitmap.width
            val h = bitmap.height
            when (format) {
                PaintExportFormat.PNG -> writeCompressed(bitmap, Bitmap.CompressFormat.PNG, 100, PaintExportFormat.PNG, meta, file)
                PaintExportFormat.JPEG -> writeCompressed(bitmap, Bitmap.CompressFormat.JPEG, 95, PaintExportFormat.JPEG, meta, file)
                PaintExportFormat.WEBP_LOSSLESS -> writeWebp(bitmap, lossless = true, meta, file)
                PaintExportFormat.WEBP_LOSSY -> writeWebp(bitmap, lossless = false, meta, file)
                PaintExportFormat.PDF -> FileOutputStream(file).buffered().use { out ->
                    exportPdf(bitmap, meta, out)
                }
                PaintExportFormat.TIFF -> {
                    FileOutputStream(file).buffered().use { out ->
                        PaintExportCodec.writeTiff(out, w, h, meta) { y, row ->
                            bitmap.getPixels(row, 0, w, 0, y, w, 1)
                        }
                    }
                    true
                }
                PaintExportFormat.BMP -> {
                    FileOutputStream(file).buffered().use { out ->
                        PaintExportCodec.writeBmp(out, w, h) { y, row ->
                            bitmap.getPixels(row, 0, w, 0, y, w, 1)
                        }
                    }
                    true
                }
                PaintExportFormat.SVG -> writeSvg(bitmap, meta, file)
            }
        } catch (_: Throwable) {
            false
        }
    }

    private fun writeCompressed(
        bitmap: Bitmap,
        compressFormat: Bitmap.CompressFormat,
        quality: Int,
        format: PaintExportFormat,
        meta: PaintExportMetadata?,
        file: File,
    ): Boolean {
        if (meta == null) {
            val ok = FileOutputStream(file).buffered().use { bitmap.compress(compressFormat, quality, it) }
            if (!ok) return false
            return true
        }
        val tmp = File.createTempFile("meta", ".img", file.parentFile)
        try {
            val ok = FileOutputStream(tmp).buffered().use { bitmap.compress(compressFormat, quality, it) }
            if (!ok) return false
            FileInputStream(tmp).buffered().use { input ->
                FileOutputStream(file).buffered().use { out ->
                    when (format) {
                        PaintExportFormat.PNG -> PaintExportCodec.writePngWithMetadata(input, out, meta)
                        PaintExportFormat.JPEG -> PaintExportCodec.writeJpegWithMetadata(input, out, meta)
                        else -> return false
                    }
                }
            }
            return true
        } finally {
            tmp.delete()
        }
    }

    @Suppress("DEPRECATION")
    private fun compressWebpFormat(lossless: Boolean): Bitmap.CompressFormat =
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            if (lossless) Bitmap.CompressFormat.WEBP_LOSSLESS else Bitmap.CompressFormat.WEBP_LOSSY
        } else {
            Bitmap.CompressFormat.WEBP
        }

    private fun writeWebp(bitmap: Bitmap, lossless: Boolean, meta: PaintExportMetadata?, file: File): Boolean {
        val cf = compressWebpFormat(lossless)
        val quality = if (lossless) 100 else 92
        if (meta == null) {
            val ok = FileOutputStream(file).buffered().use { bitmap.compress(cf, quality, it) }
            return ok
        }
        val tmp = File.createTempFile("webp", ".img", file.parentFile)
        try {
            val ok = FileOutputStream(tmp).buffered().use { bitmap.compress(cf, quality, it) }
            if (!ok) return false
            FileOutputStream(file).buffered().use { out ->
                if (!PaintExportCodec.writeWebpWithMetadata(tmp, out, meta.withSize(bitmap.width, bitmap.height))) {
                    FileInputStream(tmp).use { input -> input.copyTo(out) }
                }
            }
            return true
        } finally {
            tmp.delete()
        }
    }

    private fun writeSvg(bitmap: Bitmap, meta: PaintExportMetadata?, file: File): Boolean {
        val png = File.createTempFile("svg", ".png", file.parentFile)
        try {
            val ok = FileOutputStream(png).buffered().use { bitmap.compress(Bitmap.CompressFormat.PNG, 100, it) }
            if (!ok) return false
            FileInputStream(png).buffered().use { input ->
                FileOutputStream(file).buffered().use { out ->
                    PaintExportCodec.writeSvg(out, bitmap.width, bitmap.height, meta, input)
                }
            }
            return true
        } finally {
            png.delete()
        }
    }

    fun encode(bitmap: Bitmap, format: PaintExportFormat, meta: PaintExportMetadata?): ByteArray? {
        return when (format) {
            PaintExportFormat.PNG -> {
                val raw = compress(bitmap, Bitmap.CompressFormat.PNG, 100) ?: return null
                PaintExportCodec.embedPngMetadata(raw, meta)
            }
            PaintExportFormat.JPEG -> {
                val raw = compress(bitmap, Bitmap.CompressFormat.JPEG, 95) ?: return null
                PaintExportCodec.embedJpegMetadata(raw, meta)
            }
            PaintExportFormat.WEBP_LOSSLESS -> {
                val raw = compressWebp(bitmap, lossless = true) ?: return null
                if (meta == null) raw else PaintExportCodec.embedWebpMetadata(raw, meta.withSize(bitmap.width, bitmap.height))
            }
            PaintExportFormat.WEBP_LOSSY -> {
                val raw = compressWebp(bitmap, lossless = false) ?: return null
                if (meta == null) raw else PaintExportCodec.embedWebpMetadata(raw, meta.withSize(bitmap.width, bitmap.height))
            }
            PaintExportFormat.PDF -> exportPdf(bitmap, meta)
            PaintExportFormat.TIFF -> {
                val pixels = bitmapPixels(bitmap) ?: return null
                PaintExportCodec.encodeTiff(pixels, bitmap.width, bitmap.height, meta)
            }
            PaintExportFormat.SVG -> {
                val png = compress(bitmap, Bitmap.CompressFormat.PNG, 100) ?: return null
                PaintExportCodec.encodeSvg(png, bitmap.width, bitmap.height, meta)
            }
            PaintExportFormat.BMP -> {
                val pixels = bitmapPixels(bitmap) ?: return null
                PaintExportCodec.encodeBmp(pixels, bitmap.width, bitmap.height)
            }
        }
    }

    private fun compress(bitmap: Bitmap, format: Bitmap.CompressFormat, quality: Int): ByteArray? {
        val out = ByteArrayOutputStream()
        return if (bitmap.compress(format, quality, out)) out.toByteArray() else null
    }

    private fun compressWebp(bitmap: Bitmap, lossless: Boolean): ByteArray? {
        val out = ByteArrayOutputStream()
        val ok = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            bitmap.compress(if (lossless) Bitmap.CompressFormat.WEBP_LOSSLESS else Bitmap.CompressFormat.WEBP_LOSSY, if (lossless) 100 else 92, out)
        } else {
            @Suppress("DEPRECATION")
            bitmap.compress(Bitmap.CompressFormat.WEBP, if (lossless) 100 else 92, out)
        }
        return if (ok) out.toByteArray() else null
    }

    private fun bitmapPixels(bitmap: Bitmap): IntArray? = runCatching {
        IntArray(bitmap.width * bitmap.height).also { bitmap.getPixels(it, 0, bitmap.width, 0, 0, bitmap.width, bitmap.height) }
    }.getOrNull()

    private fun exportPdf(bitmap: Bitmap, meta: PaintExportMetadata?, out: java.io.OutputStream): Boolean =
        runCatching { writePdfDocument(bitmap, meta, out) }.getOrDefault(false)

    private fun exportPdf(bitmap: Bitmap, meta: PaintExportMetadata?): ByteArray? = runCatching {
        val out = ByteArrayOutputStream()
        writePdfDocument(bitmap, meta, out)
        out.toByteArray()
    }.getOrNull()

    /** Build and write the one-page PDF straight to [out], avoiding a full-file byte copy. */
    private fun writePdfDocument(bitmap: Bitmap, meta: PaintExportMetadata?, out: java.io.OutputStream): Boolean {
        val doc = PDDocument()
        return try {
            val w = bitmap.width.toFloat()
            val h = bitmap.height.toFloat()
            val page = PDPage(PDRectangle(w, h))
            doc.addPage(page)
            val image = LosslessFactory.createFromImage(doc, bitmap)
            PDPageContentStream(doc, page).use { cs ->
                cs.drawImage(image, 0f, 0f, w, h)
            }
            if (meta != null) {
                val info = doc.documentInformation
                if (meta.title.isNotBlank()) info.title = meta.title
                if (meta.author.isNotBlank()) info.author = meta.author
                if (meta.description.isNotBlank()) info.subject = meta.description
                if (meta.copyright.isNotBlank()) info.setCustomMetadataValue("Copyright", meta.copyright)
                if (meta.software.isNotBlank()) {
                    info.creator = meta.software
                    info.producer = meta.software
                }
                info.keywords = "xnotes, painting, drawing"
                val cal = Calendar.getInstance(TimeZone.getTimeZone("UTC")).apply { timeInMillis = meta.createdAtMs }
                info.creationDate = cal
                info.modificationDate = cal
                val xmp = pdfXmp(meta)
                doc.documentCatalog.metadata = PDMetadata(doc).apply { importXMPMetadata(xmp.toByteArray(Charsets.UTF_8)) }
            }
            doc.save(out)
            true
        } finally {
            runCatching { doc.close() }
        }
    }

    private fun pdfXmp(meta: PaintExportMetadata): String {
        val date = Instant.ofEpochMilli(meta.createdAtMs).toString()
        val sb = StringBuilder(512)
        sb.append("<?xpacket begin=\"\uFEFF\" id=\"W5M0MpCehiHzreSzNTczkc9d\"?>\n")
        sb.append("<x:xmpmeta xmlns:x=\"adobe:ns:meta/\">\n")
        sb.append(" <rdf:RDF xmlns:rdf=\"http://www.w3.org/1999/02/22-rdf-syntax-ns#\">\n")
        sb.append("  <rdf:Description rdf:about=\"\" xmlns:dc=\"http://purl.org/dc/elements/1.1/\" ")
            .append("xmlns:xmp=\"http://ns.adobe.com/xap/1.0/\" xmlns:pdf=\"http://ns.adobe.com/pdf/1.3/\"")
        if (meta.title.isNotBlank()) sb.append(" dc:title=\"").append(xml(meta.title)).append('"')
        if (meta.author.isNotBlank()) sb.append(" dc:creator=\"").append(xml(meta.author)).append('"')
        if (meta.description.isNotBlank()) sb.append(" dc:description=\"").append(xml(meta.description)).append('"')
        if (meta.copyright.isNotBlank()) sb.append(" dc:rights=\"").append(xml(meta.copyright)).append('"')
        sb.append(" xmp:CreateDate=\"").append(xml(date)).append('"')
        if (meta.software.isNotBlank()) sb.append(" xmp:CreatorTool=\"").append(xml(meta.software)).append('"')
            .append(" pdf:Producer=\"").append(xml(meta.software)).append('"')
        sb.append("/>\n </rdf:RDF>\n</x:xmpmeta>\n")
        sb.append("<?xpacket end=\"w\"?>")
        return sb.toString()
    }

    private fun xml(s: String): String = buildString(s.length + 8) {
        for (c in s) when (c) {
            '&' -> append("&amp;")
            '<' -> append("&lt;")
            '>' -> append("&gt;")
            '"' -> append("&quot;")
            '\'' -> append("&apos;")
            else -> append(c)
        }
    }

    fun safeFileStem(title: String): String {
        val clean = title.trim().replace(Regex("[\\\\/:*?\"<>|\\u0000-\\u001f]"), " ").replace(Regex("\\s+"), " ").trim().trim('.')
        return clean.take(80).ifEmpty { "painting" }
    }
}

/** Draws a stored signature as pressure-varied ink directly into an exported bitmap. */
object PaintSignatureRenderer {
    fun draw(
        canvas: Canvas,
        width: Int,
        height: Int,
        signature: PaintSignature,
        position: SignaturePosition,
        size: SignatureSize,
        color: Int = Color.rgb(22, 26, 38),
    ) {
        val box = signature.targetBox(width.toFloat(), height.toFloat(), position, size) ?: return
        val strokes = signature.mappedPoints(box)
        val ink = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE
            strokeCap = Paint.Cap.ROUND
            strokeJoin = Paint.Join.ROUND
            this.color = color
        }
        val base = max(1.6f, box.height * 0.055f)
        for (points in strokes) {
            if (points.isEmpty()) continue
            if (points.size == 1) {
                val p = points[0]
                ink.style = Paint.Style.FILL
                canvas.drawCircle(p.x, p.y, max(1.1f, base * (0.35f + 0.55f * p.pressure)), ink)
                ink.style = Paint.Style.STROKE
                continue
            }
            for (i in 1 until points.size) {
                val a = points[i - 1]
                val b = points[i]
                ink.strokeWidth = base * (0.35f + 0.65f * ((a.pressure + b.pressure) / 2f))
                canvas.drawLine(a.x, a.y, b.x, b.y, ink)
            }
        }
    }
}
