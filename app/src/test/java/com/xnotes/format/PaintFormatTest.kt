package com.xnotes.format

import com.xnotes.core.FakeImageCodec
import com.xnotes.core.FakeTextMeasurer
import com.xnotes.core.geometry.Rect
import com.xnotes.core.infinite.InfiniteDocument
import com.xnotes.core.model.Document
import com.xnotes.core.model.ImageData
import com.xnotes.core.model.Page
import com.xnotes.core.model.PaintItem
import com.xnotes.core.model.PaintLayer
import com.xnotes.core.model.deepCopy
import com.xnotes.paint.PaintEngine
import com.xnotes.paint.PaintReferences
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.File
import java.nio.file.Files
import java.util.zip.ZipEntry
import java.util.zip.ZipInputStream
import java.util.zip.ZipOutputStream

/** Painting pixels travel inside our normal `.pnote` / `.pcanva` bundles, never a separate format. */
class PaintFormatTest {
    private val imageCodec = FakeImageCodec()
    private val canvasCodec = CanvasCodec(imageCodec, FakeTextMeasurer())
    private val noteCodec = DocumentCodec(imageCodec, FakeTextMeasurer())

    private fun png(vararg bytes: Byte): File =
        File.createTempFile("paintlayer", ".png").apply { writeBytes(bytes.toList().toByteArray()); deleteOnExit() }

    private fun item(vararg layers: PaintLayer): PaintItem =
        PaintItem(Rect(10.0, 20.0, 320.0, 480.0), 320, 480, layers.toMutableList(), angle = 0.25).also {
            it.uid = "paint-uid"
            it.layer = 2
            it.locked = true
            it.link = "https://example.org"
            it.reference = com.xnotes.paint.PaintReferences.PERSPECTIVE_2
            it.referenceVisible = false
            it.dpi = 300
            it.colorProfile = "generic_cmyk"
        }

    private fun canvasBytes(doc: InfiniteDocument): ByteArray =
        ByteArrayOutputStream().also { canvasCodec.write(doc, it) }.toByteArray()

    private fun noteBytes(doc: Document): ByteArray =
        ByteArrayOutputStream().also { noteCodec.write(doc, it) }.toByteArray()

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

    @Test fun canvasRoundTripsLayeredPaintingInsidePcanva() {
        val doc = InfiniteDocument().apply {
            layers.layers.clear()
            layers.layers.addAll(listOf(com.xnotes.core.model.Layer(0, "Base"), com.xnotes.core.model.Layer(1, "Mid"), com.xnotes.core.model.Layer(2, "Top")))
            layers.active = 2
            add(
                item(
                    PaintLayer(1, "Background", visible = true, opacity = 1.0, blend = "normal", image = ImageData(png(1, 2, 3), 64, 48), reference = true),
                    PaintLayer(7, "Ink", visible = false, opacity = 0.5, blend = "multiply", image = ImageData(png(9, 8, 7), 64, 48), alphaLock = true, clipped = true),
                ),
            )
        }
        val bytes = canvasBytes(doc)
        val text = manifest(bytes)
        assertTrue(text.contains("\"format\":\"pcanva\""))
        assertTrue(text.contains("\"kind\":\"paint\""))
        assertTrue(text.contains("\"paint_w\":320"))
        assertTrue(text.contains("\"reference\":\"perspective_2\""))
        assertTrue(text.contains("\"reference_visible\":false"))
        assertTrue(text.contains("\"paint_dpi\":300"))
        assertTrue(text.contains("\"paint_profile\":\"generic_cmyk\""))
        // A drawing reference is metadata only: no extra asset/pixels are stored for it.
        assertEquals(2, Regex("image-[0-9]+\\.png").findAll(text).count())
        assertTrue(text.contains("\"blend\":\"multiply\""))
        assertTrue(text.contains("\"alpha_lock\":true"))
        assertTrue(text.contains("\"reference\":true"))
        assertTrue(canvasCodec.looksLikePaint(ByteArrayInputStream(bytes)))

        val dir = Files.createTempDirectory("paint-canvas").toFile()
        val back = canvasCodec.read(ByteArrayInputStream(bytes), imageDir = dir)
        val paint = back.items.single() as PaintItem
        assertEquals(320, paint.width)
        assertEquals(480, paint.height)
        assertEquals(com.xnotes.paint.PaintReferences.PERSPECTIVE_2, paint.reference)
        assertFalse(paint.referenceVisible)
        assertEquals(300, paint.dpi)
        assertEquals("generic_cmyk", paint.colorProfile)
        assertEquals(Rect(10.0, 20.0, 320.0, 480.0), paint.rect)
        assertEquals(0.25, paint.angle, 0.0)
        assertEquals(2, paint.layer)
        assertTrue(paint.locked)
        assertEquals("paint-uid", paint.uid)
        assertEquals("https://example.org", paint.link)
        assertEquals(2, paint.layers.size)
        assertEquals(7, paint.layers[1].id)
        assertEquals("Ink", paint.layers[1].name)
        assertFalse(paint.layers[1].visible)
        assertEquals(0.5, paint.layers[1].opacity, 0.0)
        assertEquals("multiply", paint.layers[1].blend)
        assertTrue(paint.layers[1].alphaLock)
        assertTrue(paint.layers[1].clipped)
        assertTrue(paint.layers[0].reference)
        assertFalse(paint.layers[1].reference)
        assertTrue(paint.layers[1].image.file.exists())
    }

    @Test fun noteRoundTripsPaintingInsidePnote() {
        val page = Page(400.0, 600.0).apply {
            items.add(item(PaintLayer(1, "Base", image = ImageData(png(4, 5), 64, 48))))
        }
        val doc = Document(pages = mutableListOf(page))
        doc.layers.layers.clear()
        doc.layers.layers.addAll(listOf(com.xnotes.core.model.Layer(0, "Base"), com.xnotes.core.model.Layer(1, "Mid"), com.xnotes.core.model.Layer(2, "Top")))
        val bytes = noteBytes(doc)
        assertTrue(manifest(bytes).contains("\"kind\":\"paint\""))
        val dir = Files.createTempDirectory("paint-note").toFile()
        val back = noteCodec.read(ByteArrayInputStream(bytes), imageDir = dir)
        val paint = back.pages.single().items.single() as PaintItem
        assertEquals(320, paint.width)
        assertEquals("Base", paint.layers.single().name)
        assertEquals("paint-uid", paint.uid)
        assertEquals(com.xnotes.paint.PaintReferences.PERSPECTIVE_2, paint.reference)
        assertFalse(paint.referenceVisible)
        assertEquals(300, paint.dpi)
        assertEquals("generic_cmyk", paint.colorProfile)
    }

    @Test fun plainPaintingsDefaultToNoReferenceAndDeepCopyPreservesReference() {
        val plain = PaintItem(
            Rect(0.0, 0.0, 10.0, 10.0), 16, 16,
            mutableListOf(PaintLayer(1, "Base", image = ImageData(png(1, 2, 3), 64, 48))),
        ).also { it.uid = "plain" }
        val doc = InfiniteDocument().apply {
            layers.layers.clear()
            add(plain)
        }
        val bytes = canvasBytes(doc)
        val text = manifest(bytes)
        assertFalse(text.contains("\"reference\""))
        assertFalse(text.contains("reference_visible"))
        assertFalse(text.contains("\"paint_dpi\""))
        assertFalse(text.contains("\"paint_profile\""))
        val back = canvasCodec.read(ByteArrayInputStream(bytes), imageDir = Files.createTempDirectory("paint-plain").toFile())
        val read = back.items.single() as PaintItem
        assertNull(read.reference)
        assertTrue(read.referenceVisible)
        assertEquals(150, read.dpi)
        assertEquals("srgb", read.colorProfile)
        assertNull(read.preview)
        // Deep copies keep the reference and the eye toggle; unknown ids are ignored by the model.
        val src = item(PaintLayer(1, "Base", image = ImageData(png(4, 5), 64, 48)))
        val copy = src.deepCopy(FakeTextMeasurer()) as PaintItem
        assertEquals(src.reference, copy.reference)
        assertEquals(src.referenceVisible, copy.referenceVisible)
        src.reference = "future-guide"
        assertEquals(null, PaintReferences.normalize(src.reference))
    }

    @Test fun paintingRoundTripsItsFlattenedPreviewAndKeepsItOnDeepCopy() {
        val previewBytes = byteArrayOf(11, 22, 33, 44)
        val previewFile = File.createTempFile("paintpreview", ".png").apply {
            writeBytes(previewBytes)
            deleteOnExit()
        }
        val paint = item(PaintLayer(1, "Base", image = ImageData(png(1, 2, 3), 64, 48))).apply {
            preview = ImageData(previewFile, 32, 24)
        }
        val doc = InfiniteDocument().apply {
            layers.layers.clear()
            add(paint)
        }
        val bytes = canvasBytes(doc)
        val text = manifest(bytes)
        assertTrue(text.contains("\"preview\":{"))
        assertTrue(text.contains("\"w\":32"))
        assertTrue(text.contains("\"h\":24"))
        // The preview is an extra stored asset, alongside the editable layer PNG(s).
        assertEquals(2, Regex("image-[0-9]+\\.png").findAll(text).count())

        val back = canvasCodec.read(ByteArrayInputStream(bytes), imageDir = Files.createTempDirectory("paint-preview").toFile())
        val read = back.items.single() as PaintItem
        val preview = read.preview
        assertNotNull(preview)
        val pv = preview!!
        assertEquals(32, pv.width)
        assertEquals(24, pv.height)
        assertTrue(pv.file.isFile)
        assertTrue(pv.file.readBytes().contentEquals(previewBytes))

        val copy = paint.deepCopy(FakeTextMeasurer()) as PaintItem
        assertTrue(copy.preview === paint.preview)
    }

    @Test fun noteRoundTripsFlattenedJpegPreviewAsset() {
        val previewBytes = byteArrayOf(7, 6, 5, 4)
        val previewFile = File.createTempFile("paintpreview", ".jpg").apply {
            writeBytes(previewBytes)
            deleteOnExit()
        }
        val page = Page(400.0, 600.0).apply {
            items.add(
                item(PaintLayer(1, "Base", image = ImageData(png(4, 5), 64, 48))).apply {
                    preview = ImageData(previewFile, 48, 32)
                },
            )
        }
        val doc = Document(pages = mutableListOf(page))
        doc.layers.layers.clear()
        val back = noteCodec.read(ByteArrayInputStream(noteBytes(doc)), imageDir = Files.createTempDirectory("paint-preview-note").toFile())
        val read = back.pages.single().items.single() as PaintItem
        val preview = read.preview
        assertNotNull(preview)
        val pv = preview!!
        assertEquals(48, pv.width)
        assertEquals(32, pv.height)
        assertTrue(pv.file.name.endsWith(".jpg"))
        assertTrue(pv.file.readBytes().contentEquals(previewBytes))
    }

    @Test fun placedPaintingDrawsFlattenedPreviewInsteadOfIndividualLayers() {
        val previewFile = File.createTempFile("paintpreview", ".png").apply {
            writeBytes(byteArrayOf(1, 2, 3))
            deleteOnExit()
        }
        val layers = arrayOf(
            PaintLayer(1, "Base", image = ImageData(png(1), 64, 48)),
            PaintLayer(2, "Ink", image = ImageData(png(2), 64, 48)),
        )
        val flattened = item(*layers).apply { preview = ImageData(previewFile, 64, 48) }
        val r1 = com.xnotes.core.FakeRenderer()
        flattened.paint(r1)
        assertEquals(listOf("drawImage"), r1.ops)

        // Legacy items with no stored preview still composite their editable layers.
        val legacy = item(*layers)
        val r2 = com.xnotes.core.FakeRenderer()
        legacy.paint(r2)
        assertEquals(2, r2.ops.count { it == "drawImage" })
    }

    @Test fun normalNotesAndCanvasesStayUntouchedAndAreNotPaintDocuments() {
        val canvas = InfiniteDocument()
        val bytes = canvasBytes(canvas)
        assertFalse(canvasCodec.looksLikePaint(ByteArrayInputStream(bytes)))
        assertFalse(manifest(bytes).contains("paint"))
        val note = Document(pages = mutableListOf(Page(400.0, 600.0)))
        assertFalse(manifest(noteBytes(note)).contains("paint"))
    }

    @Test fun rejectsHugePaintCanvasAndSkipsMalformedLayerAssets() {
        val huge = """{"format":"pcanva","version":1,"items":[{"kind":"paint","rect":[0,0,10,10],"paint_w":9000,"paint_h":10,"layers":[{"id":1,"asset":"assets/image-000.png"}]}]}"""
        val out = ByteArrayOutputStream()
        ZipOutputStream(out).use { zos ->
            zos.putNextEntry(ZipEntry("manifest.json").apply { method = ZipEntry.DEFLATED })
            zos.write(huge.toByteArray())
            zos.closeEntry()
        }
        val back = canvasCodec.read(ByteArrayInputStream(out.toByteArray()))
        assertTrue(back.items.isEmpty())

        val missing = """{"format":"pcanva","version":1,"items":[{"kind":"paint","rect":[0,0,10,10],"paint_w":16,"paint_h":16,"layers":[{"id":1,"asset":"assets/image-000.png"},{"id":2,"asset":"../evil.png"}]}]}"""
        val out2 = ByteArrayOutputStream()
        ZipOutputStream(out2).use { zos ->
            zos.putNextEntry(ZipEntry("manifest.json").apply { method = ZipEntry.DEFLATED })
            zos.write(missing.toByteArray())
            zos.closeEntry()
        }
        val back2 = canvasCodec.read(ByteArrayInputStream(out2.toByteArray()))
        assertTrue(back2.items.isEmpty())
    }

    @Test fun brushLibraryHasStableUniquePresets() {
        val sets = com.xnotes.paint.PaintBrushes.SETS
        val all = com.xnotes.paint.PaintBrushes.ALL
        assertEquals(38, sets.size)
        assertEquals(598, all.size)
        assertEquals(all.size, all.map { it.id }.toSet().size)
        assertTrue(all.all { it.name.isNotBlank() && it.set.isNotBlank() && it.spacing > 0f })
        assertEquals("Legacy/Round Pen", com.xnotes.paint.PaintBrushes.of("Round Pen").id)
    }

    @Test fun dryMediaBrushesUseWorldAnchoredGrainStrokes() {
        for (key in listOf("Pencils/Pangolin", "Sketching/HB Pencil", "Charcoals/Carbon Stick", "Legacy/Charcoal Pencil", "Legacy/Dry Brush")) {
            val brush = com.xnotes.paint.PaintBrushes.of(key)
            assertEquals(key, brush.id)
            assertTrue("$key should preserve paper grain", brush.grainStroke)
            assertTrue("$key should carry texture", brush.texture > 0f)
            assertTrue("$key should be pressure opacity sensitive", brush.pressureOpacity > 0.5f)
        }
    }
}
