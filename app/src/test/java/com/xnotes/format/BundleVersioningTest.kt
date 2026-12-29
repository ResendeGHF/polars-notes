package com.xnotes.format

import com.xnotes.core.FakeImageCodec
import com.xnotes.core.FakeTextMeasurer
import com.xnotes.core.infinite.InfiniteDocument
import com.xnotes.core.model.Document
import com.xnotes.core.model.ImageData
import com.xnotes.core.model.PaintItem
import com.xnotes.core.model.PaintLayer
import com.xnotes.core.model.Page
import com.xnotes.core.geometry.Rect
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.RandomAccessFile
import java.nio.file.Files
import java.util.zip.ZipEntry
import java.util.zip.ZipInputStream
import java.util.zip.ZipOutputStream

/** Version metadata, migration steps and the seekable channel read path. */
class BundleVersioningTest {
    private val imageCodec = FakeImageCodec()
    private val noteCodec = DocumentCodec(imageCodec, FakeTextMeasurer())
    private val canvasCodec = CanvasCodec(imageCodec, FakeTextMeasurer())

    private fun zip(manifest: String, asset: ByteArray? = byteArrayOf(1, 2, 3, 4)): ByteArray {
        val out = ByteArrayOutputStream()
        ZipOutputStream(out).use { zos ->
            if (asset != null) {
                zos.putNextEntry(ZipEntry("assets/image-000.png").apply { method = ZipEntry.STORED; size = asset.size.toLong(); compressedSize = asset.size.toLong(); crc = java.util.zip.CRC32().apply { update(asset) }.value })
                zos.write(asset)
                zos.closeEntry()
            }
            zos.putNextEntry(ZipEntry("manifest.json").apply { method = ZipEntry.DEFLATED })
            zos.write(manifest.toByteArray())
            zos.closeEntry()
        }
        return out.toByteArray()
    }

    private fun manifestOf(bytes: ByteArray): String {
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

    private fun tempFile(bytes: ByteArray): File =
        File.createTempFile("bundle", ".bin").apply { writeBytes(bytes); deleteOnExit() }

    @Test fun writesCurrentVersionsAndReadsThroughSeekableChannel() {
        val image = File.createTempFile("asset", ".bin").apply { writeBytes(byteArrayOf(9, 8, 7, 6)); deleteOnExit() }
        val note = Document(pages = mutableListOf(Page(100.0, 100.0).apply {
            items.add(PaintItem(
                Rect(0.0, 0.0, 64.0, 48.0), 64, 48,
                mutableListOf(PaintLayer(1, "Ink", image = ImageData(image, 64, 48))),
            ))
        }))
        val noteBytes = ByteArrayOutputStream().also { noteCodec.write(note, it) }.toByteArray()
        val noteText = manifestOf(noteBytes)
        assertTrue(noteText.contains("\"version\":${BundleMigrations.NOTE_VERSION}"))
        assertTrue(noteText.contains("\"w\":64"))
        assertTrue(noteText.contains("\"h\":48"))

        val noteFile = tempFile(noteBytes)
        val noteOut = Files.createTempDirectory("bundle-note").toFile()
        val viaChannel = RandomAccessFile(noteFile, "r").use { raf ->
            noteCodec.read(raf.channel, imageDir = noteOut)
        }
        assertNotNull(viaChannel)
        assertEquals(BundleMigrations.NOTE_VERSION, viaChannel!!.formatVersion)
        val paint = viaChannel.pages.single().items.single() as PaintItem
        assertEquals(64, paint.layers.single().image.width)
        assertEquals(48, paint.layers.single().image.height)
        assertTrue(paint.layers.single().image.file.exists())

        val canvas = InfiniteDocument().apply {
            add(PaintItem(
                Rect(0.0, 0.0, 64.0, 48.0), 64, 48,
                mutableListOf(PaintLayer(1, "Ink", image = ImageData(image, 64, 48))),
            ))
        }
        val canvasBytes = ByteArrayOutputStream().also { canvasCodec.write(canvas, it) }.toByteArray()
        assertTrue(manifestOf(canvasBytes).contains("\"version\":${BundleMigrations.CANVAS_VERSION}"))
        val canvasFile = tempFile(canvasBytes)
        val canvasOut = Files.createTempDirectory("bundle-canvas").toFile()
        val canvasChannel = RandomAccessFile(canvasFile, "r").use { raf ->
            canvasCodec.read(raf.channel, imageDir = canvasOut)
        }
        assertNotNull(canvasChannel)
        assertEquals(BundleMigrations.CANVAS_VERSION, canvasChannel!!.formatVersion)
        assertTrue(RandomAccessFile(canvasFile, "r").use { raf -> canvasCodec.looksLikePaint(raf.channel) })
        assertTrue(canvasCodec.looksLikePaint(ByteArrayInputStream(canvasBytes)))
    }

    @Test fun v1PaintBundlesMigrateWithoutRecordedLayerSizes() {
        val manifest = """{"format":"pcanva","version":1,"writer":67,"dpi":150,"items":[{"kind":"paint","rect":[0,0,64,48],"paint_w":64,"paint_h":48,"layers":[{"id":1,"asset":"assets/image-000.png"}]}]}"""
        val bytes = zip(manifest)
        val dir = Files.createTempDirectory("bundle-v1").toFile()
        val file = tempFile(bytes)
        val doc = RandomAccessFile(file, "r").use { raf -> canvasCodec.read(raf.channel, imageDir = dir) }
        assertNotNull(doc)
        assertEquals(BundleMigrations.CANVAS_VERSION, doc!!.formatVersion)
        val paint = doc.items.single() as PaintItem
        assertEquals(64, paint.layers.single().image.width)
        assertEquals(48, paint.layers.single().image.height)
    }

    @Test fun v1NotesMigrateAndUnknownFutureVersionsAreRejected() {
        val oldNote = """{"format":"pnote","version":1,"writer":109,"dpi":150,"has_pdf":false,"pages":[{"width":100,"height":100,"items":[]}]}"""
        val doc = noteCodec.read(ByteArrayInputStream(zip(oldNote, asset = null)))
        assertEquals(BundleMigrations.NOTE_VERSION, doc.formatVersion)

        val futureNote = """{"format":"pnote","version":99,"writer":109,"dpi":150,"pages":[]}"""
        assertThrows(XNoteFormatException::class.java) { noteCodec.read(ByteArrayInputStream(zip(futureNote, asset = null))) }
        val futureNoteFile = tempFile(zip(futureNote, asset = null))
        assertThrows(XNoteFormatException::class.java) {
            RandomAccessFile(futureNoteFile, "r").use { raf -> noteCodec.read(raf.channel) }
        }

        val futureCanvas = """{"format":"pcanva","version":99,"dpi":150,"items":[]}"""
        assertThrows(XCanvasFormatException::class.java) { canvasCodec.read(ByteArrayInputStream(zip(futureCanvas, asset = null))) }
        val futureCanvasFile = tempFile(zip(futureCanvas, asset = null))
        assertThrows(XCanvasFormatException::class.java) {
            RandomAccessFile(futureCanvasFile, "r").use { raf -> canvasCodec.read(raf.channel) }
        }
    }

    @Test fun channelReadReturnsNullForNonZipAndStreamLookupStillWorks() {
        val junk = tempFile(byteArrayOf(1, 2, 3, 4, 5))
        RandomAccessFile(junk, "r").use { raf ->
            assertEquals(null, noteCodec.read(raf.channel))
            assertEquals(null, canvasCodec.read(raf.channel))
            assertFalse(canvasCodec.looksLikePaint(raf.channel))
        }
    }
}
