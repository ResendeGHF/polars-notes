package com.xnotes.paint

import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.InputStream
import java.util.zip.CRC32

/** Pure-Kotlin checks for the Share as formats, metadata writers and stored signatures. */
class PaintShareTest {
    private val meta = PaintExportMetadata(
        title = "Sunset & Sea",
        author = "Ada Lovelace",
        copyright = "© 2026 Ada",
        description = "Drawing exported from xnotes",
        software = "xnotes 1.0.04",
        createdAtMs = 0L,
        width = 2,
        height = 1,
    )

    private fun pngHeaderOnly(): ByteArray {
        val out = ByteArrayOutputStream()
        out.write(byteArrayOf(137.toByte(), 80, 78, 71, 13, 10, 26, 10))
        val data = byteArrayOf(0, 0, 0, 2, 0, 0, 0, 1, 8, 6, 0, 0, 0)
        out.write(be32(data.size)); out.write("IHDR".toByteArray()); out.write(data)
        val crc = CRC32().apply { update("IHDR".toByteArray()); update(data) }
        out.write(be32(crc.value.toInt()))
        val iend = ByteArray(0)
        out.write(be32(0)); out.write("IEND".toByteArray())
        val crc2 = CRC32().apply { update("IEND".toByteArray()); update(iend) }
        out.write(be32(crc2.value.toInt()))
        return out.toByteArray()
    }

    private fun be32(v: Int) = byteArrayOf((v ushr 24).toByte(), (v ushr 16).toByte(), (v ushr 8).toByte(), v.toByte())
    private fun le32(b: ByteArray, at: Int): Int =
        (b[at].toInt() and 255) or ((b[at + 1].toInt() and 255) shl 8) or ((b[at + 2].toInt() and 255) shl 16) or ((b[at + 3].toInt() and 255) shl 24)
    private fun le16(b: ByteArray, at: Int): Int = (b[at].toInt() and 255) or ((b[at + 1].toInt() and 255) shl 8)

    @Test fun pngTextChunksAreStandardAndCarryConfiguredMetadata() {
        val png = pngHeaderOnly()
        val out = PaintExportCodec.embedPngMetadata(png, meta)
        assertTrue(out.size > png.size)
        // Signature + IHDR stay first, then iTXt chunks, then the rest of the original PNG.
        assertArrayEquals(png.copyOfRange(0, 33), out.copyOfRange(0, 33))
        assertArrayEquals(png.copyOfRange(png.size - 12, png.size), out.copyOfRange(out.size - 12, out.size))
        val text = String(out, Charsets.ISO_8859_1)
        assertTrue(text.contains("Title")) ; assertTrue(text.contains("Sunset & Sea"))
        assertTrue(text.contains("Author")); assertTrue(text.contains("Ada Lovelace"))
        assertTrue(text.contains("Software")); assertTrue(text.contains("xnotes 1.0.04"))
        assertTrue(text.contains("Creation Time")); assertTrue(text.contains("Copyright"))
        // Walk chunks and verify every CRC is valid.
        var pos = 8
        var chunks = 0
        while (pos + 12 <= out.size) {
            val len = ((out[pos].toInt() and 255) shl 24) or ((out[pos + 1].toInt() and 255) shl 16) or ((out[pos + 2].toInt() and 255) shl 8) or (out[pos + 3].toInt() and 255)
            val type = String(out, pos + 4, 4, Charsets.US_ASCII)
            val crc = CRC32().apply { update(out, pos + 4, 4 + len) }.value.toInt()
            val stored = ((out[pos + 8 + len].toInt() and 255) shl 24) or ((out[pos + 9 + len].toInt() and 255) shl 16) or ((out[pos + 10 + len].toInt() and 255) shl 8) or (out[pos + 11 + len].toInt() and 255)
            assertEquals("CRC for $type", crc, stored)
            pos += 12 + len
            chunks++
        }
        assertEquals(out.size, pos)
        assertTrue(chunks >= 7)
        // No metadata requested: bytes are untouched.
        assertArrayEquals(png, PaintExportCodec.embedPngMetadata(png, null))
    }

    @Test fun jpegGetsAWellFormedExifApp1Segment() {
        val jpeg = byteArrayOf(0xFF.toByte(), 0xD8.toByte(), 0xFF.toByte(), 0xE0.toByte(), 0x00, 0x02, 0xFF.toByte(), 0xD9.toByte())
        val out = PaintExportCodec.embedJpegMetadata(jpeg, meta)
        assertTrue(out.size > jpeg.size)
        assertEquals(0xFF, out[0].toInt() and 255)
        assertEquals(0xD8, out[1].toInt() and 255)
        assertEquals(0xFF, out[2].toInt() and 255)
        assertEquals(0xE1, out[3].toInt() and 255)
        val segLen = ((out[4].toInt() and 255) shl 8) or (out[5].toInt() and 255)
        assertEquals("Exif", String(out, 6, 4, Charsets.US_ASCII))
        assertEquals(0, out[10].toInt()); assertEquals(0, out[11].toInt())
        assertEquals('I'.code.toByte(), out[12]); assertEquals('I'.code.toByte(), out[13])
        assertEquals(42, le16(out, 14))
        val text = String(out, Charsets.UTF_8)
        assertTrue(text.contains("Sunset & Sea"))
        assertTrue(text.contains("Ada Lovelace"))
        assertTrue(text.contains("© 2026 Ada"))
        assertTrue(text.contains("xnotes 1.0.04"))
        // Original JPEG bytes continue right after APP1.
        val after = 4 + segLen
        assertEquals(0xFF, out[after].toInt() and 255)
        assertEquals(0xE0, out[after + 1].toInt() and 255)
        assertArrayEquals(jpeg, PaintExportCodec.embedJpegMetadata(jpeg, null))
    }

    @Test fun webpGetsAnExtendedVp8xContainerWithExifChunk() {
        // Minimal simple WebP: RIFF WEBP + one VP8L chunk.
        val vp8l = byteArrayOf(0x2F, 0x00, 0x00, 0x00, 0x00)
        val riff = ByteArrayOutputStream()
        riff.write("RIFF".toByteArray()); riff.write(byteArrayOf(0, 0, 0, 0)); riff.write("WEBP".toByteArray())
        riff.write("VP8L".toByteArray()); riff.write(byteArrayOf(vp8l.size.toByte(), 0, 0, 0)); riff.write(vp8l); riff.write(0)
        val simple = riff.toByteArray()
        val out = PaintExportCodec.embedWebpMetadata(simple, meta)
        assertEquals("RIFF", String(out, 0, 4, Charsets.US_ASCII))
        assertEquals("WEBP", String(out, 8, 4, Charsets.US_ASCII))
        assertEquals(out.size - 8, le32(out, 4))
        // VP8X is the first chunk after the 12-byte header.
        assertEquals("VP8X", String(out, 12, 4, Charsets.US_ASCII))
        val vp8xSize = le32(out, 16)
        assertEquals(10, vp8xSize)
        val flags = out[20].toInt() and 255
        assertTrue("EXIF flag must be set", flags and 0x08 != 0)
        // Canvas dimensions stored as width-1 / height-1 little endian 24-bit.
        assertEquals(1, (out[24].toInt() and 255) or ((out[25].toInt() and 255) shl 8) or ((out[26].toInt() and 255) shl 16))
        // Original VP8L payload preserved and an EXIF chunk added.
        val text = String(out, Charsets.ISO_8859_1)
        assertTrue(text.contains("VP8L"))
        assertTrue(text.contains("EXIF"))
        assertTrue(String(out, Charsets.UTF_8).contains("Sunset & Sea"))
        assertTrue(String(out, Charsets.UTF_8).contains("Ada Lovelace"))
        // Even chunk lengths are padded, so total length may be odd; RIFF size still matches.
        assertEquals(out.size - 8, le32(out, 4))
        assertArrayEquals(simple, PaintExportCodec.embedWebpMetadata(simple, null))
    }

    @Test fun tiffCarriesRgbPixelsAndStandardIfdMetadata() {
        val pixels = intArrayOf(0xFFFF0000.toInt(), 0xFF0000FF.toInt()) // red, blue (2 × 1)
        val tiff = PaintExportCodec.encodeTiff(pixels, 2, 1, meta)
        assertEquals('I'.code.toByte(), tiff[0]); assertEquals('I'.code.toByte(), tiff[1])
        assertEquals(42, le16(tiff, 2))
        val ifd = le32(tiff, 4)
        assertEquals(8, ifd)
        val count = le16(tiff, ifd)
        var width = -1; var height = -1; var stripOffset = -1; var desc = ""
        for (i in 0 until count) {
            val pos = ifd + 2 + i * 12
            val tag = le16(tiff, pos)
            val type = le16(tiff, pos + 2)
            val n = le32(tiff, pos + 4)
            val valueOff = le32(tiff, pos + 8)
            when (tag) {
                256 -> width = valueOff
                257 -> height = valueOff
                273 -> stripOffset = valueOff
                270 -> if (type == 2) desc = String(tiff, valueOff, n - 1, Charsets.UTF_8)
            }
        }
        assertEquals(2, width)
        assertEquals(1, height)
        assertTrue("metadata should include title", desc.contains("Sunset & Sea"))
        assertTrue(String(tiff, Charsets.UTF_8).contains("Ada Lovelace"))
        assertTrue(String(tiff, Charsets.UTF_8).contains("xnotes 1.0.04"))
        assertTrue(stripOffset > 0 && stripOffset + 6 <= tiff.size)
        // RGB order in strip.
        assertArrayEquals(byteArrayOf(0xFF.toByte(), 0, 0, 0, 0, 0xFF.toByte()), tiff.copyOfRange(stripOffset, stripOffset + 6))
        // Without metadata, tags still describe a valid image and no Artist/Description are present.
        val plain = PaintExportCodec.encodeTiff(pixels, 2, 1, null)
        assertFalse(String(plain, Charsets.UTF_8).contains("Ada Lovelace"))
    }

    @Test fun bmpAndSvgAreValidAndPortable() {
        val pixels = intArrayOf(0xFFFF0000.toInt(), 0xFF00FF00.toInt())
        val bmp = PaintExportCodec.encodeBmp(pixels, 2, 1)
        assertEquals('B'.code.toByte(), bmp[0]); assertEquals('M'.code.toByte(), bmp[1])
        assertEquals(bmp.size, le32(bmp, 2))
        assertEquals(54, le32(bmp, 10))
        assertEquals(2, le32(bmp, 18)); assertEquals(1, le32(bmp, 22))
        assertEquals(24, le16(bmp, 28))
        // Bottom-up rows, padded to 4 bytes: BGR red, then BGR green.
        assertArrayEquals(
            byteArrayOf(0, 0, 0xFF.toByte(), 0, 0xFF.toByte(), 0, 0, 0),
            bmp.copyOfRange(54, 62),
        )
        val png = pngHeaderOnly()
        val svg = String(PaintExportCodec.encodeSvg(png, 2, 1, meta), Charsets.UTF_8)
        assertTrue(svg.startsWith("<?xml"))
        assertTrue(svg.contains("width=\"2\" height=\"1\""))
        assertTrue(svg.contains("<title>Sunset &amp; Sea</title>"))
        assertTrue(svg.contains("dc:creator=\"Ada Lovelace\""))
        assertTrue(svg.contains("dc:rights=\"© 2026 Ada\""))
        assertTrue(svg.contains("data:image/png;base64,"))
        val plainSvg = String(PaintExportCodec.encodeSvg(png, 2, 1, null), Charsets.UTF_8)
        assertFalse(plainSvg.contains("<metadata>"))
        assertFalse(plainSvg.contains("Ada Lovelace"))
    }

    @Test fun streamingEncodersMatchBufferedEncoders() {
        val png = pngHeaderOnly()
        val pngStream = ByteArrayOutputStream().also { out ->
            PaintExportCodec.writePngWithMetadata(chunked(png), out, meta)
        }.toByteArray()
        assertArrayEquals(PaintExportCodec.embedPngMetadata(png, meta), pngStream)
        val pngPlain = ByteArrayOutputStream().also { out ->
            PaintExportCodec.writePngWithMetadata(ByteArrayInputStream(png), out, null)
        }.toByteArray()
        assertArrayEquals(png, pngPlain)

        val jpeg = byteArrayOf(0xFF.toByte(), 0xD8.toByte(), 0xFF.toByte(), 0xE0.toByte(), 0x00, 0x02, 0xFF.toByte(), 0xD9.toByte())
        val jpegStream = ByteArrayOutputStream().also { out ->
            PaintExportCodec.writeJpegWithMetadata(chunked(jpeg), out, meta)
        }.toByteArray()
        assertArrayEquals(PaintExportCodec.embedJpegMetadata(jpeg, meta), jpegStream)
        val notJpeg = byteArrayOf(1, 2, 3)
        val notJpegOut = ByteArrayOutputStream().also { out ->
            PaintExportCodec.writeJpegWithMetadata(ByteArrayInputStream(notJpeg), out, meta)
        }.toByteArray()
        assertArrayEquals(notJpeg, notJpegOut)

        val vp8l = byteArrayOf(0x2F, 0x00, 0x00, 0x00, 0x00)
        val riff = ByteArrayOutputStream()
        riff.write("RIFF".toByteArray()); riff.write(byteArrayOf(0, 0, 0, 0)); riff.write("WEBP".toByteArray())
        riff.write("VP8L".toByteArray()); riff.write(byteArrayOf(vp8l.size.toByte(), 0, 0, 0)); riff.write(vp8l); riff.write(0)
        val simple = riff.toByteArray()
        val tmpWebp = java.io.File.createTempFile("paint", ".webp")
        try {
            tmpWebp.writeBytes(simple)
            val webpStream = ByteArrayOutputStream().also { out ->
                assertTrue(PaintExportCodec.writeWebpWithMetadata(tmpWebp, out, meta))
            }.toByteArray()
            assertArrayEquals(PaintExportCodec.embedWebpMetadata(simple, meta), webpStream)
            val webpPlain = ByteArrayOutputStream().also { out ->
                assertTrue(PaintExportCodec.writeWebpWithMetadata(tmpWebp, out, null))
            }.toByteArray()
            assertArrayEquals(simple, webpPlain)
            val notWebp = java.io.File.createTempFile("paint", ".bin")
            try {
                notWebp.writeBytes(byteArrayOf(1, 2, 3, 4, 5, 6, 7, 8, 9, 10, 11, 12))
                val untouched = ByteArrayOutputStream()
                assertFalse(PaintExportCodec.writeWebpWithMetadata(notWebp, untouched, meta))
                assertEquals(0, untouched.size())
            } finally {
                notWebp.delete()
            }
        } finally {
            tmpWebp.delete()
        }

        val pixels = intArrayOf(0xFFFF0000.toInt(), 0xFF0000FF.toInt())
        val tiffStream = ByteArrayOutputStream().also { out ->
            PaintExportCodec.writeTiff(out, 2, 1, meta) { y, row ->
                row[0] = pixels[y * 2]
                row[1] = pixels[y * 2 + 1]
            }
        }.toByteArray()
        assertArrayEquals(PaintExportCodec.encodeTiff(pixels, 2, 1, meta), tiffStream)

        val bmpStream = ByteArrayOutputStream().also { out ->
            PaintExportCodec.writeBmp(out, 2, 1) { y, row ->
                row[0] = pixels[y * 2]
                row[1] = pixels[y * 2 + 1]
            }
        }.toByteArray()
        assertArrayEquals(PaintExportCodec.encodeBmp(pixels, 2, 1), bmpStream)

        // Row callback receives rows in top-down order even though BMP writes bottom-up.
        val seen = ArrayList<Int>()
        val multiRow = intArrayOf(0xFFFF0000.toInt(), 0xFF00FF00.toInt(), 0xFF0000FF.toInt(), 0xFFFFFFFF.toInt())
        PaintExportCodec.writeBmp(ByteArrayOutputStream(), 2, 2) { y, row ->
            seen += y
            row[0] = multiRow[y * 2]
            row[1] = multiRow[y * 2 + 1]
        }
        assertEquals(listOf(1, 0), seen)

        val svgStream = ByteArrayOutputStream().also { out ->
            PaintExportCodec.writeSvg(out, 2, 1, meta, chunked(png))
        }.toByteArray()
        assertArrayEquals(PaintExportCodec.encodeSvg(png, 2, 1, meta), svgStream)
    }

    private fun chunked(bytes: ByteArray): InputStream = object : InputStream() {
        private var pos = 0
        override fun read(): Int = if (pos < bytes.size) bytes[pos++].toInt() and 0xFF else -1
        override fun read(b: ByteArray, off: Int, len: Int): Int {
            if (pos >= bytes.size) return -1
            val n = minOf(len, 3, bytes.size - pos)
            bytes.copyInto(b, off, pos, pos + n)
            pos += n
            return n
        }
    }

    @Test fun formatsCoverRasterDocumentAndVectorExports() {
        assertEquals(
            setOf("png", "jpeg", "webp_lossless", "webp_lossy", "pdf", "tiff", "svg", "bmp"),
            PaintExportFormat.entries.map { it.id }.toSet(),
        )
        assertTrue(PaintExportFormat.PNG.supportsMetadata)
        assertFalse(PaintExportFormat.BMP.supportsMetadata)
        assertEquals(PaintExportFormat.JPEG, PaintExportFormat.fromId("jpeg"))
        assertEquals(PaintExportFormat.PNG, PaintExportFormat.fromId("missing"))
    }

    @Test fun signatureCodecRoundTripsAndStaysNormalized() {
        val sig = PaintSignature(
            strokes = listOf(
                SignatureStroke(listOf(SignaturePoint(0.1f, 0.4f, 0.3f), SignaturePoint(0.5f, 0.8f, 0.9f))),
                SignatureStroke(listOf(SignaturePoint(0.7f, 0.2f, 0.6f), SignaturePoint(0.95f, 0.55f, 1f))),
            ),
            aspect = 3f,
        )
        val encoded = PaintSignatureCodec.encode(sig)
        assertTrue(encoded.startsWith(PaintSignatureCodec.HEADER))
        val back = PaintSignatureCodec.decode(encoded)
        assertNotNull(back)
        assertEquals(2, back!!.strokes.size)
        assertEquals(3f, back.aspect, 0.001f)
        assertEquals(0.1f, back.strokes[0].points[0].x, 0.001f)
        assertEquals(0.9f, back.strokes[0].points[1].pressure, 0.001f)
        assertNull(PaintSignatureCodec.decode("not a signature"))
        assertNull(PaintSignatureCodec.decode("xnotes-signature-v1\n"))
        // Out-of-range points are clamped, never trusted blindly.
        val clamped = PaintSignatureCodec.decode("xnotes-signature-v1\ns=2,-1,9")
        assertNotNull(clamped)
        val p = clamped!!.strokes.single().points.single()
        assertEquals(1f, p.x, 0f); assertEquals(0f, p.y, 0f); assertEquals(1f, p.pressure, 0f)
    }

    @Test fun signatureBoxesKeepInkInsideTheCanvasForEveryPlacement() {
        val sig = PaintSignature(
            strokes = listOf(SignatureStroke(listOf(SignaturePoint(0.1f, 0.2f, 0.5f), SignaturePoint(0.9f, 0.8f, 1f)))),
            aspect = 3f,
        )
        assertFalse(sig.isEmpty)
        assertNull(PaintSignature().targetBox(1000f, 800f, SignaturePosition.BOTTOM_RIGHT, SignatureSize.MEDIUM))
        val boxes = SignaturePosition.entries.map { pos ->
            val box = sig.targetBox(1000f, 800f, pos, SignatureSize.MEDIUM)
            assertNotNull("box for $pos", box)
            val b = box!!
            assertTrue(b.left >= 0f && b.top >= 0f && b.left + b.width <= 1000f && b.top + b.height <= 800f)
            val mapped = sig.mappedPoints(b).single()
            for (pt in mapped) {
                assertTrue(pt.x in b.left - 0.01f..b.left + b.width + 0.01f)
                assertTrue(pt.y in b.top - 0.01f..b.top + b.height + 0.01f)
            }
            pos to b
        }.toMap()
        assertTrue(boxes[SignaturePosition.TOP_LEFT]!!.left < boxes[SignaturePosition.TOP_RIGHT]!!.left)
        assertTrue(boxes[SignaturePosition.TOP_LEFT]!!.top < boxes[SignaturePosition.BOTTOM_LEFT]!!.top)
        val small = sig.targetBox(1000f, 800f, SignaturePosition.BOTTOM_RIGHT, SignatureSize.SMALL)!!
        val large = sig.targetBox(1000f, 800f, SignaturePosition.BOTTOM_RIGHT, SignatureSize.LARGE)!!
        assertTrue(small.width < large.width)
        // Both orientations are supported.
        assertNotNull(sig.targetBox(800f, 1200f, SignaturePosition.CENTER, SignatureSize.MEDIUM))
    }
}
