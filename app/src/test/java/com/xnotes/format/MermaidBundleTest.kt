package com.xnotes.format

import com.xnotes.core.FakeImageCodec
import com.xnotes.core.FakeTextMeasurer
import com.xnotes.core.geometry.Rect
import com.xnotes.core.infinite.InfiniteDocument
import com.xnotes.core.model.Document
import com.xnotes.core.model.ImageData
import com.xnotes.core.model.ImageItem
import com.xnotes.core.model.MermaidPng
import com.xnotes.core.model.Page
import com.xnotes.platform.PngBadges
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.File
import java.nio.file.Files
import java.util.zip.ZipEntry
import java.util.zip.ZipInputStream

/** A Mermaid preview image keeps its embedded source/theme through both native bundle codecs. */
class MermaidBundleTest {
    private val imageCodec = FakeImageCodec()
    private val text = FakeTextMeasurer()
    private val noteCodec = DocumentCodec(imageCodec, text)
    private val canvasCodec = CanvasCodec(imageCodec, text)
    private val source = "sequenceDiagram\n    A->>B: hello"

    private fun markedPng(): ByteArray = MermaidPng.embed(
        byteArrayOf(
            137.toByte(), 80, 78, 71, 13, 10, 26, 10,
            0, 0, 0, 13, 73, 72, 68, 82,
            0, 0, 0, 1, 0, 0, 0, 1, 8, 6, 0, 0, 0,
            31, 21, 196.toByte(), 137.toByte(),
            0, 0, 0, 0, 73, 69, 78, 68, 174.toByte(), 66, 96, 130.toByte(),
        ),
        source,
        "dark",
    )

    private fun manifest(bytes: ByteArray): String {
        ZipInputStream(ByteArrayInputStream(bytes)).use { zis ->
            var e = zis.nextEntry
            while (e != null) {
                if (e.name == "manifest.json") return zis.readBytes().decodeToString()
                zis.closeEntry()
                e = zis.nextEntry
            }
        }
        return ""
    }

    @Test fun noteRoundTripKeepsDiagramMarkerAndSource() {
        val image = File.createTempFile("mermaid", ".png").apply { writeBytes(markedPng()); deleteOnExit() }
        val item = ImageItem(ImageData(image, 64, 48), Rect(10.0, 20.0, 320.0, 240.0))
        val doc = Document(pages = mutableListOf(Page(1000.0, 1400.0, mutableListOf(item))))
        val out = ByteArrayOutputStream()
        noteCodec.write(doc, out)
        val bytes = out.toByteArray()
        assertTrue(manifest(bytes).contains("\"kind\":\"image\""))
        val dir = Files.createTempDirectory("mermaid-note").toFile().apply { deleteOnExit() }
        val back = noteCodec.read(ByteArrayInputStream(bytes), imageDir = dir)
        val read = back.pages.single().items.single() as ImageItem
        assertEquals(PngBadges.MERMAID, PngBadges.kind(read.image.file.path))
        val spec = MermaidPng.readSpec(read.image.file)
        assertNotNull(spec)
        assertEquals(source, spec!!.source)
        assertEquals("dark", spec.theme)
    }

    @Test fun canvasRoundTripKeepsDiagramMarkerAndSource() {
        val image = File.createTempFile("mermaid", ".png").apply { writeBytes(markedPng()); deleteOnExit() }
        val doc = InfiniteDocument().apply {
            layers.layers.clear()
            add(ImageItem(ImageData(image, 64, 48), Rect(5.0, 6.0, 300.0, 220.0)))
        }
        val out = ByteArrayOutputStream()
        canvasCodec.write(doc, out)
        val dir = Files.createTempDirectory("mermaid-canvas").toFile().apply { deleteOnExit() }
        val back = canvasCodec.read(ByteArrayInputStream(out.toByteArray()), imageDir = dir)
        val read = back.items.single() as ImageItem
        assertEquals(PngBadges.MERMAID, PngBadges.kind(read.image.file.path))
        val spec = MermaidPng.readSpec(read.image.file)
        assertNotNull(spec)
        assertEquals(source, spec!!.source)
        assertEquals("dark", spec.theme)
    }
}
