package com.xnotes.format

import com.xnotes.core.FakeImageCodec
import com.xnotes.core.FakeTextMeasurer
import com.xnotes.core.geometry.Rect
import com.xnotes.core.infinite.InfiniteDocument
import com.xnotes.core.model.ImageData
import com.xnotes.core.model.ImageItem
import com.xnotes.core.model.Stroke
import com.xnotes.core.stroke.Sample
import com.xnotes.core.tools.Tool
import com.xnotes.core.tools.ToolDefaults
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.io.RandomAccessFile
import java.nio.file.Files
import java.util.zip.ZipEntry
import java.util.zip.ZipInputStream
import java.util.zip.ZipOutputStream

/**
 * The canvas in-place save: [CanvasCodec.writeTail] and [ZipTail.splice] must produce a bundle
 * that [CanvasCodec.read] reads back whole, whether the canvas has no assets at all or a small
 * stored image ahead of the manifest.
 */
class CanvasZipTailTest {

    private val codec = CanvasCodec(FakeImageCodec(), FakeTextMeasurer())

    private fun imageFile(bytes: ByteArray): File =
        File.createTempFile("img", null).apply { writeBytes(bytes); deleteOnExit() }

    private fun canvasWith(strokes: Int, image: File? = null): InfiniteDocument {
        val doc = InfiniteDocument()
        if (image != null) doc.add(ImageItem(ImageData(image, 8, 8), Rect(0.0, 0.0, 8.0, 8.0)))
        repeat(strokes) { i ->
            doc.add(
                Stroke(
                    Tool.PEN,
                    ToolDefaults.configFor(Tool.PEN),
                    mutableListOf(Sample(i + 1.5, 2.25, 1.0), Sample(i + 3.5, 4.75, 0.5)),
                ),
            )
        }
        return doc
    }

    private fun write(doc: InfiniteDocument, to: File) {
        FileOutputStream(to).use { codec.write(doc, it) }
    }

    private fun splice(file: File, doc: InfiniteDocument): Long {
        val assets = codec.imageAssets(doc)
        val audio = codec.audioAssets(doc)
        val keepCount = codec.storedEntries(doc, assets, audio).size
        val dir = FileInputStream(file).use { ZipTail.read(it.channel) } ?: return -1
        val ordered = dir.entries.sortedBy { it.localOffset }
        val tailStart = ordered[keepCount].localOffset
        val tmp = File.createTempFile("tail", ".zip").apply { deleteOnExit() }
        FileOutputStream(tmp).use { out ->
            ZipOutputStream(out).use { zos ->
                codec.writeTail(zos, doc, assets, audio)
            }
        }
        return FileInputStream(tmp).use { tail ->
            val tailDir = ZipTail.read(tail.channel)!!
            RandomAccessFile(file, "rw").use { raf ->
                ZipTail.splice(raf.channel, tailStart, ordered.subList(0, keepCount), tail.channel, tailDir)
            }
        }
    }

    private fun entriesOf(file: File): List<String> {
        val names = mutableListOf<String>()
        ZipInputStream(FileInputStream(file)).use { zis ->
            var e = zis.nextEntry
            while (e != null) {
                names += e.name
                zis.readBytes()
                zis.closeEntry()
                e = zis.nextEntry
            }
        }
        return names
    }

    private fun readBack(file: File): InfiniteDocument {
        val imageDir = Files.createTempDirectory("xnotes-canvas-splice").toFile()
        return FileInputStream(file).use { codec.read(it.channel, imageDir = imageDir)!! }
    }

    @Test fun anAssetlessCanvasSplicesFromTheStart() {
        val file = File.createTempFile("plain", ".pcanva").apply { deleteOnExit() }
        write(canvasWith(2), file)
        assertTrue("test canvas should be small", file.length() < 1024 * 1024)

        val length = splice(file, canvasWith(5))

        assertTrue(length > 0)
        assertEquals(length, file.length())
        assertEquals(listOf("manifest.json"), entriesOf(file))
        assertEquals(5, readBack(file).items.size)
    }

    @Test fun aStoredImageSurvivesACanvasSplice() {
        val bytes = ByteArray(64) { (it % 53).toByte() }
        val image = imageFile(bytes)
        val file = File.createTempFile("imgcanvas", ".pcanva").apply { deleteOnExit() }
        write(canvasWith(1, image), file)
        val before = FileInputStream(file).use { ZipTail.read(it.channel) }!!
        val tailStart = before.entries.sortedBy { it.localOffset }[1].localOffset
        val prefix = ByteArray(tailStart.toInt())
        FileInputStream(file).use { it.read(prefix) }

        val length = splice(file, canvasWith(4, image))
        assertTrue(length > 0)
        assertEquals(listOf("assets/image-000.png", "manifest.json"), entriesOf(file))
        val after = ByteArray(tailStart.toInt())
        FileInputStream(file).use { it.read(after) }
        assertArrayEquals("the stored image prefix must not be rewritten", prefix, after)

        val back = readBack(file)
        assertEquals(5, back.items.size)
        assertArrayEquals(bytes, (back.items[0] as ImageItem).image.file.readBytes())
    }

    @Test fun splicingTwiceStaysValid() {
        val file = File.createTempFile("twice", ".pcanva").apply { deleteOnExit() }
        write(canvasWith(1), file)
        splice(file, canvasWith(6))
        splice(file, canvasWith(3))

        assertEquals(3, readBack(file).items.size)
        assertEquals(listOf("manifest.json"), entriesOf(file))
    }

    @Test fun aSplicedCanvasMatchesOneWrittenWhole() {
        val image = imageFile(ByteArray(128) { 7 })
        val spliced = File.createTempFile("spliced", ".pcanva").apply { deleteOnExit() }
        val whole = File.createTempFile("whole", ".pcanva").apply { deleteOnExit() }
        write(canvasWith(2, image), spliced)
        val edited = canvasWith(5, image)
        splice(spliced, edited)
        write(edited, whole)

        assertEquals(entriesOf(whole), entriesOf(spliced))
        assertEquals(readBack(whole).items.size, readBack(spliced).items.size)
    }
}
