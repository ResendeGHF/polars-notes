package com.xnotes.format

import com.xnotes.core.FakeImageCodec
import com.xnotes.core.FakeTextMeasurer
import com.xnotes.core.geometry.Rect
import com.xnotes.core.model.Document
import com.xnotes.core.model.ImageData
import com.xnotes.core.model.ImageItem
import com.xnotes.core.model.Model3D
import com.xnotes.core.model.Model3DMarker
import com.xnotes.core.model.Page
import com.xnotes.platform.MathAnimPng
import com.xnotes.platform.PngBadges
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.RandomAccessFile
import java.nio.file.Files

/** Bundle round-trip for interactive 3D image frames and their raw model assets. */
class Model3DBundleTest {
    private val codec = DocumentCodec(FakeImageCodec(), FakeTextMeasurer())

    private fun markedPng(): ByteArray {
        val png = byteArrayOf(
            137.toByte(), 80, 78, 71, 13, 10, 26, 10,
            0, 0, 0, 13, 73, 72, 68, 82,
            0, 0, 0, 1, 0, 0, 0, 1, 8, 6, 0, 0, 0,
            31, 21, 196.toByte(), 137.toByte(),
            0, 0, 0, 0, 73, 69, 78, 68, 174.toByte(), 66, 96, 130.toByte(),
        )
        return Model3DMarker.embed(png, "stl", "Teapot")
    }

    @Test fun badgeDetectionSurvivesReopenAndExtensionlessWorkFiles() {
        // A 3D picture reopened from a bundle used to lose its badge because temp image files had
        // no .png suffix and the renderer gated marker detection on the file name.
        val marked = markedPng()
        val preview = File.createTempFile("preview", ".png").apply { writeBytes(marked); deleteOnExit() }
        val raw = File.createTempFile("model", ".stl").apply { writeBytes("solid teapot\nendsolid teapot".toByteArray()); deleteOnExit() }
        val item = ImageItem(ImageData(preview, 64, 64), Rect(10.0, 20.0, 300.0, 300.0))
        item.model = Model3D(raw, "stl", "Teapot")
        val doc = Document(pages = mutableListOf(Page(1000.0, 1400.0, mutableListOf(item))))
        val out = ByteArrayOutputStream()
        codec.write(doc, out)

        val parent = Files.createTempDirectory("model-badge").toFile().apply { deleteOnExit() }
        val reopened = codec.read(ByteArrayInputStream(out.toByteArray()), imageDir = File(parent, "stream").apply { mkdirs() })
        val rItem = reopened.pages.single().items.single() as ImageItem
        assertEquals(PngBadges.MODEL_3D, PngBadges.kind(rItem.image.file.path))
        assertTrue(rItem.image.file.name.endsWith(".png"))

        // Extensionless work files (old bundles/insert paths) must still resolve by content.
        val noExt = File(parent, "img-work-file").apply { writeBytes(marked) }
        assertEquals(PngBadges.MODEL_3D, PngBadges.kind(noExt.path))
        val anim = File(parent, "anim-work-file").apply { writeBytes(MathAnimPng.embed(markedPng(), "{\"tab\":\"GRAPH2D\"}")) }
        assertEquals(PngBadges.MATH_ANIM, PngBadges.kind(anim.path))
        val plain = File(parent, "plain-work-file").apply { writeBytes(byteArrayOf(1, 2, 3, 4, 5, 6, 7, 8)) }
        assertEquals(PngBadges.NONE, PngBadges.kind(plain.path))
        assertEquals(PngBadges.NONE, PngBadges.kind(File(parent, "missing").path))
    }

    @Test fun modelMetadataAndRawAssetRoundTripStreamAndChannel() {
        val preview = File.createTempFile("preview", ".png").apply { writeBytes(markedPng()); deleteOnExit() }
        val raw = File.createTempFile("model", ".stl").apply { writeBytes("solid teapot\nendsolid teapot".toByteArray()); deleteOnExit() }
        val item = ImageItem(ImageData(preview, 64, 64), Rect(10.0, 20.0, 300.0, 300.0))
        item.model = Model3D(raw, "stl", "Teapot")
        val doc = Document(pages = mutableListOf(Page(1000.0, 1400.0, mutableListOf(item))))
        val out = ByteArrayOutputStream()
        codec.write(doc, out)
        val bytes = out.toByteArray()

        val parent = Files.createTempDirectory("model-read").toFile().apply { deleteOnExit() }
        val viaStream = codec.read(ByteArrayInputStream(bytes), imageDir = File(parent, "stream").apply { mkdirs() })
        val sItem = viaStream.pages.single().items.single() as ImageItem
        assertNotNull(sItem.model)
        assertEquals("stl", sItem.model!!.format)
        assertEquals("Teapot", sItem.model!!.title)
        assertEquals("solid teapot\nendsolid teapot", sItem.model!!.file!!.readText())

        val file = File.createTempFile("model-bundle", ".pnote").apply { writeBytes(bytes); deleteOnExit() }
        val dir = File(parent, "channel").apply { mkdirs() }
        val viaChannel = RandomAccessFile(file, "r").use { raf -> codec.read(raf.channel, imageDir = dir) }
        val cItem = viaChannel!!.pages.single().items.single() as ImageItem
        assertEquals("Teapot", cItem.model!!.title)
        assertEquals("solid teapot\nendsolid teapot", cItem.model!!.file!!.readText())
        assertEquals(listOf("assets/model-000.stl"), codec.modelAssets(doc).map { it.second })
    }
}
