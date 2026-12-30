package com.xnotes.format

import com.xnotes.core.FakeImageCodec
import com.xnotes.core.FakeTextMeasurer
import com.xnotes.core.geometry.Rect
import com.xnotes.core.model.Document
import com.xnotes.core.model.ImageData
import com.xnotes.core.model.ImageItem
import com.xnotes.core.model.Model3D
import com.xnotes.core.model.Page
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Test
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.RandomAccessFile
import java.nio.file.Files

/** Bundle round-trip for interactive 3D image frames and their raw model assets. */
class Model3DBundleTest {
    private val codec = DocumentCodec(FakeImageCodec(), FakeTextMeasurer())

    @Test fun modelMetadataAndRawAssetRoundTripStreamAndChannel() {
        val preview = File.createTempFile("preview", ".png").apply { writeBytes(byteArrayOf(1, 2, 3, 4, 5)); deleteOnExit() }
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
