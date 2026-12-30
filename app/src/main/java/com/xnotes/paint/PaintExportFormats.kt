package com.xnotes.paint

import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.FilterOutputStream
import java.io.InputStream
import java.io.OutputStream
import java.io.RandomAccessFile
import java.time.Instant
import java.time.ZoneOffset
import java.time.format.DateTimeFormatter
import java.util.Base64
import java.util.Locale
import java.util.zip.CRC32

/** Formats offered by the pixel-paint Share as / Export flow. */
enum class PaintExportFormat(
    val id: String,
    val extension: String,
    val mime: String,
    /** Whether this format has standard metadata fields we write when the user enables metadata. */
    val supportsMetadata: Boolean,
) {
    PNG("png", "png", "image/png", true),
    JPEG("jpeg", "jpg", "image/jpeg", true),
    WEBP_LOSSLESS("webp_lossless", "webp", "image/webp", true),
    WEBP_LOSSY("webp_lossy", "webp", "image/webp", true),
    PDF("pdf", "pdf", "application/pdf", true),
    TIFF("tiff", "tif", "image/tiff", true),
    SVG("svg", "svg", "image/svg+xml", true),
    BMP("bmp", "bmp", "image/bmp", false);

    companion object {
        fun fromId(id: String?): PaintExportFormat = entries.firstOrNull { it.id == id } ?: PNG
    }
}

/** Metadata written into an exported image/file using the target format's own standard fields. */
data class PaintExportMetadata(
    val title: String = "",
    val author: String = "",
    val copyright: String = "",
    val description: String = "",
    val software: String = "xnotes",
    val createdAtMs: Long = System.currentTimeMillis(),
    val width: Int = 0,
    val height: Int = 0,
) {
    fun withSize(w: Int, h: Int): PaintExportMetadata = copy(width = w, height = h)
}

/**
 * Pure image-container metadata and raw encoders shared by the Android exporter and unit tests.
 * No Android classes are used here so everything can be checked on the JVM.
 */
object PaintExportCodec {

    // --- PNG text chunks (iTXt, UTF-8) ---

    private fun pngMetadataChunks(meta: PaintExportMetadata): List<ByteArray> {
        val chunks = ArrayList<ByteArray>()
        fun text(key: String, value: String) {
            val v = value.trim()
            if (v.isNotEmpty()) chunks += pngTextChunk(key, v)
        }
        text("Title", meta.title)
        text("Author", meta.author)
        text("Description", meta.description)
        text("Copyright", meta.copyright)
        text("Software", meta.software)
        text("Creation Time", Instant.ofEpochMilli(meta.createdAtMs).toString())
        return chunks
    }

    fun embedPngMetadata(png: ByteArray, meta: PaintExportMetadata?): ByteArray {
        if (meta == null || !isPng(png)) return png
        val ihdrEnd = pngIhdrEnd(png) ?: return png
        val chunks = pngMetadataChunks(meta)
        if (chunks.isEmpty()) return png
        val out = ByteArrayOutputStream(png.size + chunks.sumOf { it.size })
        out.write(png, 0, ihdrEnd)
        for (c in chunks) out.write(c)
        out.write(png, ihdrEnd, png.size - ihdrEnd)
        return out.toByteArray()
    }

    /** Stream a PNG from [input] to [output], inserting standard iTXt metadata chunks after IHDR. */
    fun writePngWithMetadata(input: InputStream, output: OutputStream, meta: PaintExportMetadata?) {
        if (meta == null) {
            copyStream(input, output)
            return
        }
        val signature = byteArrayOf(137.toByte(), 80, 78, 71, 13, 10, 26, 10)
        val head = ByteArray(16)
        val got = readUpTo(input, head)
        if (got < head.size) {
            output.write(head, 0, got)
            copyStream(input, output)
            return
        }
        if (!head.copyOfRange(0, 8).contentEquals(signature) ||
            String(head, 12, 4, Charsets.US_ASCII) != "IHDR"
        ) {
            output.write(head, 0, got)
            copyStream(input, output)
            return
        }
        val ihdrLen = getBe32(head, 8)
        if (ihdrLen < 0 || ihdrLen > 1 shl 20) {
            output.write(head, 0, got)
            copyStream(input, output)
            return
        }
        val ihdrTail = ByteArray(ihdrLen + 4)
        val tailGot = readUpTo(input, ihdrTail)
        output.write(head)
        output.write(ihdrTail, 0, tailGot)
        if (tailGot < ihdrTail.size) return
        for (c in pngMetadataChunks(meta)) output.write(c)
        copyStream(input, output)
    }

    private fun pngTextChunk(keyword: String, text: String): ByteArray {
        val kw = keyword.toByteArray(Charsets.ISO_8859_1)
        val txt = text.toByteArray(Charsets.UTF_8)
        // keyword, NUL, compression flag 0, method 0, empty language, empty translated keyword, UTF-8 text
        val data = ByteArray(kw.size + 5 + txt.size)
        var at = 0
        kw.copyInto(data, at); at += kw.size
        data[at++] = 0
        data[at++] = 0
        data[at++] = 0
        data[at++] = 0
        data[at++] = 0
        txt.copyInto(data, at)
        val chunk = ByteArray(4 + 4 + data.size + 4)
        putBe32(chunk, 0, data.size)
        "iTXt".toByteArray(Charsets.US_ASCII).copyInto(chunk, 4)
        data.copyInto(chunk, 8)
        val crc = CRC32()
        crc.update(chunk, 4, 4 + data.size)
        putBe32(chunk, 8 + data.size, crc.value.toInt())
        return chunk
    }

    private fun isPng(b: ByteArray): Boolean {
        if (b.size < 8 + 12 + 4) return false
        val sig = byteArrayOf(137.toByte(), 80, 78, 71, 13, 10, 26, 10)
        for (i in sig.indices) if (b[i] != sig[i]) return false
        return String(b, 12, 4, Charsets.US_ASCII) == "IHDR"
    }

    private fun pngIhdrEnd(b: ByteArray): Int? {
        val len = getBe32(b, 8)
        if (len < 0) return null
        val end = 8 + 4 + 4 + len + 4
        return end.takeIf { it <= b.size }
    }

    // --- JPEG EXIF APP1 ---

    fun embedJpegMetadata(jpeg: ByteArray, meta: PaintExportMetadata?): ByteArray {
        if (meta == null || jpeg.size < 4 || (jpeg[0].toInt() and 0xFF) != 0xFF || (jpeg[1].toInt() and 0xFF) != 0xD8) return jpeg
        val exif = exifTiff(meta)
        val payload = ByteArray(6 + exif.size)
        "Exif".toByteArray(Charsets.US_ASCII).copyInto(payload, 0)
        payload[4] = 0
        payload[5] = 0
        exif.copyInto(payload, 6)
        val segLen = payload.size + 2
        if (segLen > 0xFFFF) return jpeg
        val out = ByteArray(jpeg.size + 2 + segLen)
        out[0] = 0xFF.toByte(); out[1] = 0xD8.toByte()
        out[2] = 0xFF.toByte(); out[3] = 0xE1.toByte()
        out[4] = ((segLen ushr 8) and 0xFF).toByte()
        out[5] = (segLen and 0xFF).toByte()
        payload.copyInto(out, 6)
        jpeg.copyInto(out, 6 + payload.size, 2, jpeg.size)
        return out
    }

    /** Stream a JPEG from [input] to [output], inserting an EXIF APP1 segment after SOI. */
    fun writeJpegWithMetadata(input: InputStream, output: OutputStream, meta: PaintExportMetadata?) {
        if (meta == null) {
            copyStream(input, output)
            return
        }
        val soi = ByteArray(2)
        val got = readUpTo(input, soi)
        if (got < 2 || (soi[0].toInt() and 0xFF) != 0xFF || (soi[1].toInt() and 0xFF) != 0xD8) {
            output.write(soi, 0, got)
            copyStream(input, output)
            return
        }
        val exif = exifTiff(meta)
        val segLen = 2 + 6 + exif.size
        if (segLen > 0xFFFF) {
            output.write(soi)
            copyStream(input, output)
            return
        }
        output.write(soi)
        output.write(0xFF); output.write(0xE1)
        output.write((segLen ushr 8) and 0xFF); output.write(segLen and 0xFF)
        output.write("Exif".toByteArray(Charsets.US_ASCII))
        output.write(0); output.write(0)
        output.write(exif)
        copyStream(input, output)
    }

    // --- WebP EXIF chunk (extended VP8X container) ---

    fun embedWebpMetadata(webp: ByteArray, meta: PaintExportMetadata?): ByteArray {
        if (meta == null || !isWebP(webp)) return webp
        val chunks = parseRiffChunks(webp) ?: return webp
        val oldVp8x = chunks.firstOrNull { it.id == "VP8X" }
        var flags = oldVp8x?.data?.firstOrNull()?.toInt()?.and(0xFF) ?: 0
        flags = flags or 0x08 // EXIF present
        val oldW = oldVp8x?.data?.takeIf { it.size >= 10 }?.let { ((it[4].toInt() and 0xFF)) or ((it[5].toInt() and 0xFF) shl 8) or ((it[6].toInt() and 0xFF) shl 16) }?.plus(1) ?: 0
        val oldH = oldVp8x?.data?.takeIf { it.size >= 10 }?.let { ((it[7].toInt() and 0xFF)) or ((it[8].toInt() and 0xFF) shl 8) or ((it[9].toInt() and 0xFF) shl 16) }?.plus(1) ?: 0
        val w = (if (meta.width > 0) meta.width else oldW).coerceIn(1, 16_777_216)
        val h = (if (meta.height > 0) meta.height else oldH).coerceIn(1, 16_777_216)
        val vp8x = ByteArray(10)
        vp8x[0] = flags.toByte()
        putLe24(vp8x, 4, w - 1)
        putLe24(vp8x, 7, h - 1)
        val body = ByteArrayOutputStream()
        body.write("WEBP".toByteArray(Charsets.US_ASCII))
        writeRiffChunk(body, "VP8X", vp8x)
        for (c in chunks) {
            if (c.id == "VP8X" || c.id == "EXIF") continue
            writeRiffChunk(body, c.id, c.data)
        }
        writeRiffChunk(body, "EXIF", exifTiff(meta))
        val bytes = body.toByteArray()
        val out = ByteArray(8 + bytes.size)
        "RIFF".toByteArray(Charsets.US_ASCII).copyInto(out, 0)
        putLe32(out, 4, bytes.size)
        bytes.copyInto(out, 8)
        return out
    }

    /**
     * Stream a compressed WebP file [input] to [output], rewriting it as an extended VP8X
     * container carrying [meta] as EXIF without holding the encoded image in memory. Returns
     * false without writing anything when [input] is not a RIFF/WEBP file.
     */
    fun writeWebpWithMetadata(input: File, output: OutputStream, meta: PaintExportMetadata?): Boolean {
        val length = input.length()
        if (length < 12) return false
        RandomAccessFile(input, "r").use { raf ->
            val header = ByteArray(12)
            raf.readFully(header)
            if (String(header, 0, 4, Charsets.US_ASCII) != "RIFF" ||
                String(header, 8, 4, Charsets.US_ASCII) != "WEBP"
            ) return false
            if (meta == null) {
                output.write(header)
                copyFileRange(raf, 12L, length - 12L, output, ByteArray(64 * 1024))
                return true
            }
            class Span(val id: String, val offset: Long, val len: Int)
            val spans = ArrayList<Span>()
            var pos = 12L
            var oldW = 0
            var oldH = 0
            var flags = 0
            val chunk = ByteArray(8)
            while (pos + 8 <= length) {
                raf.seek(pos)
                raf.readFully(chunk)
                val id = String(chunk, 0, 4, Charsets.US_ASCII)
                val len = getLe32(chunk, 4)
                if (len < 0 || pos + 8L + len > length) return false
                if (id == "VP8X") {
                    if (len < 10) return false
                    val d = ByteArray(10)
                    raf.readFully(d)
                    flags = d[0].toInt() and 0xFF
                    oldW = ((d[4].toInt() and 0xFF) or ((d[5].toInt() and 0xFF) shl 8) or ((d[6].toInt() and 0xFF) shl 16)) + 1
                    oldH = ((d[7].toInt() and 0xFF) or ((d[8].toInt() and 0xFF) shl 8) or ((d[9].toInt() and 0xFF) shl 16)) + 1
                } else if (id != "EXIF") {
                    spans += Span(id, pos + 8, len)
                }
                pos += 8 + len + (len and 1)
            }
            flags = flags or 0x08 // EXIF present
            val w = (if (meta.width > 0) meta.width else oldW).coerceIn(1, 16_777_216)
            val h = (if (meta.height > 0) meta.height else oldH).coerceIn(1, 16_777_216)
            val vp8x = ByteArray(10)
            vp8x[0] = flags.toByte()
            putLe24(vp8x, 4, w - 1)
            putLe24(vp8x, 7, h - 1)
            val exif = exifTiff(meta)
            var bodySize = 4L + 8 + 10
            for (s in spans) bodySize += 8 + s.len + (s.len and 1)
            bodySize += 8 + exif.size + (exif.size and 1)
            if (bodySize > 0xFFFF_FFFFL) return false
            val outHeader = ByteArray(12)
            "RIFF".toByteArray(Charsets.US_ASCII).copyInto(outHeader, 0)
            putLe32(outHeader, 4, bodySize.toInt())
            "WEBP".toByteArray(Charsets.US_ASCII).copyInto(outHeader, 8)
            output.write(outHeader)
            "VP8X".toByteArray(Charsets.US_ASCII).copyInto(chunk, 0)
            putLe32(chunk, 4, 10)
            output.write(chunk)
            output.write(vp8x)
            val buf = ByteArray(64 * 1024)
            for (s in spans) {
                s.id.toByteArray(Charsets.US_ASCII).copyInto(chunk, 0)
                putLe32(chunk, 4, s.len)
                output.write(chunk)
                copyFileRange(raf, s.offset, s.len.toLong(), output, buf)
                if ((s.len and 1) == 1) output.write(0)
            }
            "EXIF".toByteArray(Charsets.US_ASCII).copyInto(chunk, 0)
            putLe32(chunk, 4, exif.size)
            output.write(chunk)
            output.write(exif)
            if ((exif.size and 1) == 1) output.write(0)
            return true
        }
    }

    private fun copyFileRange(raf: RandomAccessFile, offset: Long, count: Long, out: OutputStream, buf: ByteArray) {
        raf.seek(offset)
        var remaining = count
        while (remaining > 0) {
            val n = raf.read(buf, 0, minOf(buf.size.toLong(), remaining).toInt())
            if (n < 0) error("unexpected end of file")
            out.write(buf, 0, n)
            remaining -= n
        }
    }

    private fun isWebP(b: ByteArray): Boolean =
        b.size >= 12 &&
            String(b, 0, 4, Charsets.US_ASCII) == "RIFF" &&
            String(b, 8, 4, Charsets.US_ASCII) == "WEBP"

    private class RiffChunk(val id: String, val data: ByteArray)

    private fun parseRiffChunks(webp: ByteArray): List<RiffChunk>? {
        var pos = 12
        val out = ArrayList<RiffChunk>()
        while (pos + 8 <= webp.size) {
            val id = String(webp, pos, 4, Charsets.US_ASCII)
            val len = getLe32(webp, pos + 4)
            if (len < 0 || pos + 8L + len > webp.size) return null
            out += RiffChunk(id, webp.copyOfRange(pos + 8, pos + 8 + len))
            pos += 8 + len + (len and 1)
        }
        return out
    }

    private fun writeRiffChunk(out: ByteArrayOutputStream, id: String, data: ByteArray) {
        out.write(id.toByteArray(Charsets.US_ASCII))
        writeLe32(out, data.size)
        out.write(data)
        if ((data.size and 1) == 1) out.write(0)
    }

    // --- TIFF (uncompressed RGB) with standard IFD metadata ---

    fun encodeTiff(argb: IntArray, width: Int, height: Int, meta: PaintExportMetadata?): ByteArray {
        require(width > 0 && height > 0) { "invalid image size" }
        require(argb.size >= width * height) { "pixel buffer too small" }
        val pixelBytes = width.toLong() * height.toLong() * 3L
        require(pixelBytes <= Int.MAX_VALUE - 1024) { "image too large" }
        val pixels = ByteArray(pixelBytes.toInt())
        var p = 0
        for (i in 0 until width * height) {
            val c = argb[i]
            pixels[p++] = ((c shr 16) and 0xFF).toByte()
            pixels[p++] = ((c shr 8) and 0xFF).toByte()
            pixels[p++] = (c and 0xFF).toByte()
        }
        val entries = ArrayList<TiffEntry>()
        entries += TiffEntry.long(256, width) // ImageWidth
        entries += TiffEntry.long(257, height) // ImageLength
        entries += TiffEntry.shorts(258, intArrayOf(8, 8, 8)) // BitsPerSample
        entries += TiffEntry.short(259, 1) // Compression: none
        entries += TiffEntry.short(262, 2) // Photometric: RGB
        entries += TiffEntry.long(273, 0) // StripOffsets (patched below)
        entries += TiffEntry.short(277, 3) // SamplesPerPixel
        entries += TiffEntry.long(278, height) // RowsPerStrip
        entries += TiffEntry.long(279, pixels.size) // StripByteCounts
        entries += TiffEntry.rational(282, 150, 1) // XResolution
        entries += TiffEntry.rational(283, 150, 1) // YResolution
        entries += TiffEntry.short(284, 1) // PlanarConfiguration
        entries += TiffEntry.short(296, 2) // ResolutionUnit: inch
        entries += TiffEntry.short(274, 1) // Orientation: top-left
        if (meta != null) metadataEntries(meta).forEach { entries += it }
        val sorted = entries.sortedBy { it.tag }
        val layout = tiffLayout(sorted)
        val stripIndex = sorted.indexOfFirst { it.tag == 273 }
        val patched = sorted.toMutableList()
        patched[stripIndex] = TiffEntry.long(273, layout.extraOffset)
        return buildTiff(patched, pixels)
    }

    // --- BMP (24-bit, no standard text metadata) ---

    fun encodeBmp(argb: IntArray, width: Int, height: Int): ByteArray {
        require(width > 0 && height > 0) { "invalid image size" }
        require(argb.size >= width * height) { "pixel buffer too small" }
        val rowSize = (width * 3 + 3) and 3.inv()
        val imageSize = rowSize.toLong() * height.toLong()
        require(imageSize <= Int.MAX_VALUE - 54) { "image too large" }
        val fileSize = 54 + imageSize.toInt()
        val out = ByteArray(fileSize)
        out[0] = 'B'.code.toByte(); out[1] = 'M'.code.toByte()
        putLe32(out, 2, fileSize)
        putLe32(out, 10, 54)
        putLe32(out, 14, 40)
        putLe32(out, 18, width)
        putLe32(out, 22, height)
        putLe16(out, 26, 1)
        putLe16(out, 28, 24)
        putLe32(out, 30, 0)
        putLe32(out, 34, imageSize.toInt())
        putLe32(out, 38, 2835)
        putLe32(out, 42, 2835)
        var at = 54
        for (y in height - 1 downTo 0) {
            val row = y * width
            for (x in 0 until width) {
                val c = argb[row + x]
                out[at++] = (c and 0xFF).toByte()
                out[at++] = ((c shr 8) and 0xFF).toByte()
                out[at++] = ((c shr 16) and 0xFF).toByte()
            }
            repeat(rowSize - width * 3) { out[at++] = 0 }
        }
        return out
    }

    /**
     * Stream a 24-bit bottom-up BMP from a row callback (`row(y, dst)` fills [dst] with width
     * ARGB pixels), avoiding a full-image IntArray and output ByteArray.
     */
    fun writeBmp(out: OutputStream, width: Int, height: Int, row: (y: Int, dst: IntArray) -> Unit) {
        require(width > 0 && height > 0) { "invalid image size" }
        val rowSize = (width * 3 + 3) and 3.inv()
        val imageSize = rowSize.toLong() * height.toLong()
        require(imageSize <= Int.MAX_VALUE - 54) { "image too large" }
        val header = ByteArray(54)
        header[0] = 'B'.code.toByte(); header[1] = 'M'.code.toByte()
        putLe32(header, 2, 54 + imageSize.toInt())
        putLe32(header, 10, 54)
        putLe32(header, 14, 40)
        putLe32(header, 18, width)
        putLe32(header, 22, height)
        putLe16(header, 26, 1)
        putLe16(header, 28, 24)
        putLe32(header, 30, 0)
        putLe32(header, 34, imageSize.toInt())
        putLe32(header, 38, 2835)
        putLe32(header, 42, 2835)
        out.write(header)
        val rowBuf = ByteArray(rowSize)
        val pixels = IntArray(width)
        for (y in height - 1 downTo 0) {
            row(y, pixels)
            var at = 0
            for (x in 0 until width) {
                val c = pixels[x]
                rowBuf[at++] = (c and 0xFF).toByte()
                rowBuf[at++] = ((c shr 8) and 0xFF).toByte()
                rowBuf[at++] = ((c shr 16) and 0xFF).toByte()
            }
            out.write(rowBuf)
        }
    }

    /**
     * Stream an uncompressed RGB TIFF from a row callback, avoiding the full-resolution RGB pixel
     * array and output array that [encodeTiff] built in memory.
     */
    fun writeTiff(out: OutputStream, width: Int, height: Int, meta: PaintExportMetadata?, row: (y: Int, dst: IntArray) -> Unit) {
        require(width > 0 && height > 0) { "invalid image size" }
        val pixelBytes = width.toLong() * height.toLong() * 3L
        require(pixelBytes <= Int.MAX_VALUE - 1024) { "image too large" }
        val entries = ArrayList<TiffEntry>()
        entries += TiffEntry.long(256, width)
        entries += TiffEntry.long(257, height)
        entries += TiffEntry.shorts(258, intArrayOf(8, 8, 8))
        entries += TiffEntry.short(259, 1)
        entries += TiffEntry.short(262, 2)
        entries += TiffEntry.long(273, 0)
        entries += TiffEntry.short(277, 3)
        entries += TiffEntry.long(278, height)
        entries += TiffEntry.long(279, pixelBytes.toInt())
        entries += TiffEntry.rational(282, 150, 1)
        entries += TiffEntry.rational(283, 150, 1)
        entries += TiffEntry.short(284, 1)
        entries += TiffEntry.short(296, 2)
        entries += TiffEntry.short(274, 1)
        if (meta != null) metadataEntries(meta).forEach { entries += it }
        val sorted = entries.sortedBy { it.tag }
        val layout = tiffLayout(sorted)
        val stripIndex = sorted.indexOfFirst { it.tag == 273 }
        val patched = sorted.toMutableList()
        patched[stripIndex] = TiffEntry.long(273, layout.extraOffset)
        out.write(buildTiffHeader(patched, layout))
        val pixels = IntArray(width)
        val rowBuf = ByteArray(width * 3)
        for (y in 0 until height) {
            row(y, pixels)
            var at = 0
            for (x in 0 until width) {
                val c = pixels[x]
                rowBuf[at++] = ((c shr 16) and 0xFF).toByte()
                rowBuf[at++] = ((c shr 8) and 0xFF).toByte()
                rowBuf[at++] = (c and 0xFF).toByte()
            }
            out.write(rowBuf)
        }
    }

    // --- SVG wrapper around a lossless PNG, with metadata and standard RDF/Dublin Core ---

    private fun svgPrefix(width: Int, height: Int, meta: PaintExportMetadata?): String {
        val sb = StringBuilder(768)
        sb.append("<?xml version=\"1.0\" encoding=\"UTF-8\"?>\n")
        sb.append("<svg xmlns=\"http://www.w3.org/2000/svg\" xmlns:xlink=\"http://www.w3.org/1999/xlink\" ")
            .append("xmlns:rdf=\"http://www.w3.org/1999/02/22-rdf-syntax-ns#\" ")
            .append("xmlns:dc=\"http://purl.org/dc/elements/1.1/\" ")
            .append("xmlns:xmp=\"http://ns.adobe.com/xap/1.0/\" ")
            .append("width=\"").append(width).append("\" height=\"").append(height)
            .append("\" viewBox=\"0 0 ").append(width).append(' ').append(height).append("\">\n")
        if (meta != null) {
            val date = Instant.ofEpochMilli(meta.createdAtMs).toString()
            if (meta.title.isNotBlank()) sb.append("  <title>").append(xml(meta.title)).append("</title>\n")
            if (meta.description.isNotBlank()) sb.append("  <desc>").append(xml(meta.description)).append("</desc>\n")
            sb.append("  <metadata>\n    <rdf:RDF>\n      <rdf:Description rdf:about=\"\"")
            if (meta.title.isNotBlank()) sb.append(" dc:title=\"").append(xml(meta.title)).append('"')
            if (meta.author.isNotBlank()) sb.append(" dc:creator=\"").append(xml(meta.author)).append('"')
            if (meta.description.isNotBlank()) sb.append(" dc:description=\"").append(xml(meta.description)).append('"')
            if (meta.copyright.isNotBlank()) sb.append(" dc:rights=\"").append(xml(meta.copyright)).append('"')
            sb.append(" xmp:CreateDate=\"").append(xml(date)).append('"')
            if (meta.software.isNotBlank()) sb.append(" xmp:CreatorTool=\"").append(xml(meta.software)).append('"')
            sb.append("/>\n    </rdf:RDF>\n  </metadata>\n")
        }
        sb.append("  <image x=\"0\" y=\"0\" width=\"").append(width).append("\" height=\"").append(height)
            .append("\" preserveAspectRatio=\"none\" xlink:href=\"data:image/png;base64,")
        return sb.toString()
    }

    fun encodeSvg(png: ByteArray, width: Int, height: Int, meta: PaintExportMetadata?): ByteArray {
        val out = ByteArrayOutputStream(png.size * 4 / 3 + 1024)
        writeSvg(out, width, height, meta, ByteArrayInputStream(png))
        return out.toByteArray()
    }

    /** Stream an SVG wrapper around a losslessly compressed PNG read from [png]. */
    fun writeSvg(out: OutputStream, width: Int, height: Int, meta: PaintExportMetadata?, png: InputStream) {
        out.write(svgPrefix(width, height, meta).toByteArray(Charsets.UTF_8))
        val nonClosing = object : FilterOutputStream(out) {
            override fun close() { flush() }
        }
        val b64 = Base64.getEncoder().wrap(nonClosing)
        copyStream(png, b64)
        b64.close()
        out.write("\"/>\n</svg>\n".toByteArray(Charsets.UTF_8))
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

    // --- shared EXIF/TIFF metadata ---

    private fun metadataEntries(meta: PaintExportMetadata): List<TiffEntry> {
        val out = ArrayList<TiffEntry>()
        val desc = listOf(meta.title.trim(), meta.description.trim()).filter { it.isNotEmpty() }.joinToString(" — ")
        if (desc.isNotEmpty()) out += TiffEntry.ascii(270, desc) // ImageDescription
        out += TiffEntry.ascii(271, "xnotes") // Make
        out += TiffEntry.ascii(272, "xnotes painting") // Model
        if (meta.software.isNotBlank()) out += TiffEntry.ascii(305, meta.software) // Software
        out += TiffEntry.ascii(306, exifDate(meta.createdAtMs)) // DateTime
        if (meta.author.isNotBlank()) out += TiffEntry.ascii(315, meta.author) // Artist
        if (meta.copyright.isNotBlank()) out += TiffEntry.ascii(33432, meta.copyright) // Copyright
        return out
    }

    private fun exifTiff(meta: PaintExportMetadata): ByteArray {
        val entries = ArrayList<TiffEntry>()
        metadataEntries(meta).forEach { entries += it }
        entries += TiffEntry.short(274, 1) // Orientation
        entries += TiffEntry.rational(282, 150, 1)
        entries += TiffEntry.rational(283, 150, 1)
        entries += TiffEntry.short(296, 2)
        return buildTiff(entries, ByteArray(0))
    }

    private fun exifDate(epochMs: Long): String =
        DateTimeFormatter.ofPattern("yyyy:MM:dd HH:mm:ss", Locale.US)
            .format(Instant.ofEpochMilli(epochMs).atZone(ZoneOffset.UTC))

    private class TiffEntry(val tag: Int, val type: Int, val count: Int, val data: ByteArray) {
        companion object {
            fun ascii(tag: Int, value: String): TiffEntry {
                val raw = value.toByteArray(Charsets.UTF_8)
                val data = raw.copyOf(raw.size + 1)
                return TiffEntry(tag, 2, data.size, data)
            }
            fun short(tag: Int, value: Int): TiffEntry = shorts(tag, intArrayOf(value))
            fun shorts(tag: Int, values: IntArray): TiffEntry {
                val data = ByteArray(values.size * 2)
                for (i in values.indices) putLe16(data, i * 2, values[i])
                return TiffEntry(tag, 3, values.size, data)
            }
            fun long(tag: Int, value: Int): TiffEntry {
                val data = ByteArray(4)
                putLe32(data, 0, value)
                return TiffEntry(tag, 4, 1, data)
            }
            fun rational(tag: Int, num: Int, den: Int): TiffEntry {
                val data = ByteArray(8)
                putLe32(data, 0, num)
                putLe32(data, 4, den)
                return TiffEntry(tag, 5, 1, data)
            }
        }
    }

    private class TiffLayout(val offsets: IntArray, val extraOffset: Int)

    private fun tiffLayout(sorted: List<TiffEntry>): TiffLayout {
        val ifdOffset = 8
        val ifdSize = 2 + 12 * sorted.size + 4
        var dataOffset = ifdOffset + ifdSize
        val offsets = IntArray(sorted.size) { -1 }
        for (i in sorted.indices) {
            val data = sorted[i].data
            if (data.size > 4) {
                offsets[i] = dataOffset
                dataOffset += data.size
                if ((dataOffset and 1) == 1) dataOffset++
            }
        }
        return TiffLayout(offsets, dataOffset)
    }

    private fun buildTiffHeader(entries: List<TiffEntry>, layout: TiffLayout): ByteArray {
        val out = ByteArray(layout.extraOffset)
        out[0] = 'I'.code.toByte(); out[1] = 'I'.code.toByte()
        putLe16(out, 2, 42)
        putLe32(out, 4, 8)
        putLe16(out, 8, entries.size)
        for (i in entries.indices) {
            val e = entries[i]
            val pos = 10 + i * 12
            putLe16(out, pos, e.tag)
            putLe16(out, pos + 2, e.type)
            putLe32(out, pos + 4, e.count)
            if (e.data.size <= 4) {
                e.data.copyInto(out, pos + 8)
            } else {
                putLe32(out, pos + 8, layout.offsets[i])
                e.data.copyInto(out, layout.offsets[i])
            }
        }
        // next IFD = 0 (already zeroed)
        return out
    }

    private fun buildTiff(unsorted: List<TiffEntry>, extra: ByteArray): ByteArray {
        val entries = unsorted.sortedBy { it.tag }
        val layout = tiffLayout(entries)
        val header = buildTiffHeader(entries, layout)
        val out = header.copyOf(header.size + extra.size)
        extra.copyInto(out, header.size)
        return out
    }

    private fun readUpTo(input: InputStream, buf: ByteArray): Int {
        var off = 0
        while (off < buf.size) {
            val n = input.read(buf, off, buf.size - off)
            if (n < 0) break
            off += n
        }
        return off
    }

    private fun copyStream(input: InputStream, output: OutputStream) {
        val buf = ByteArray(64 * 1024)
        while (true) {
            val n = input.read(buf)
            if (n < 0) return
            output.write(buf, 0, n)
        }
    }

    // --- little/big endian helpers ---

    private fun getBe32(b: ByteArray, at: Int): Int =
        ((b[at].toInt() and 0xFF) shl 24) or ((b[at + 1].toInt() and 0xFF) shl 16) or
            ((b[at + 2].toInt() and 0xFF) shl 8) or (b[at + 3].toInt() and 0xFF)

    private fun putBe32(b: ByteArray, at: Int, v: Int) {
        b[at] = (v ushr 24).toByte(); b[at + 1] = (v ushr 16).toByte()
        b[at + 2] = (v ushr 8).toByte(); b[at + 3] = v.toByte()
    }

    private fun getLe32(b: ByteArray, at: Int): Int =
        (b[at].toInt() and 0xFF) or ((b[at + 1].toInt() and 0xFF) shl 8) or
            ((b[at + 2].toInt() and 0xFF) shl 16) or ((b[at + 3].toInt() and 0xFF) shl 24)

    private fun putLe16(b: ByteArray, at: Int, v: Int) {
        b[at] = (v and 0xFF).toByte(); b[at + 1] = ((v ushr 8) and 0xFF).toByte()
    }

    private fun putLe32(b: ByteArray, at: Int, v: Int) {
        b[at] = (v and 0xFF).toByte(); b[at + 1] = ((v ushr 8) and 0xFF).toByte()
        b[at + 2] = ((v ushr 16) and 0xFF).toByte(); b[at + 3] = ((v ushr 24) and 0xFF).toByte()
    }

    private fun putLe24(b: ByteArray, at: Int, v: Int) {
        b[at] = (v and 0xFF).toByte(); b[at + 1] = ((v ushr 8) and 0xFF).toByte(); b[at + 2] = ((v ushr 16) and 0xFF).toByte()
    }

    private fun writeLe32(out: ByteArrayOutputStream, v: Int) {
        out.write(v and 0xFF); out.write((v ushr 8) and 0xFF); out.write((v ushr 16) and 0xFF); out.write((v ushr 24) and 0xFF)
    }
}
