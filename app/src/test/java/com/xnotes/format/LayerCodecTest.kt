package com.xnotes.format

import com.xnotes.core.FakeImageCodec
import com.xnotes.core.FakeTextMeasurer
import com.xnotes.core.geometry.Pt
import com.xnotes.core.geometry.Rect
import com.xnotes.core.infinite.InfiniteDocument
import com.xnotes.core.model.Document
import com.xnotes.core.model.Layer
import com.xnotes.core.model.Page
import com.xnotes.core.model.ShapeItem
import com.xnotes.core.model.Stroke
import com.xnotes.core.model.TapeItem
import com.xnotes.core.model.TapeMode
import com.xnotes.core.model.TapeShape
import com.xnotes.core.shapes.ShapeKind
import com.xnotes.core.stroke.Sample
import com.xnotes.core.tools.InkPalette
import com.xnotes.core.tools.Tool
import com.xnotes.core.tools.ToolConfig
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.util.zip.ZipInputStream

class LayerCodecTest {
    private val measurer = FakeTextMeasurer()
    private val canvasCodec = CanvasCodec(FakeImageCodec(), measurer)
    private val noteCodec = DocumentCodec(FakeImageCodec(), measurer)

    private fun stroke(layer: Int, tool: Tool = Tool.PEN): Stroke =
        Stroke(tool, ToolConfig(), mutableListOf(Sample(1.0, 2.0, 0.8), Sample(4.0, 5.0, 0.9))).apply { this.layer = layer }

    private fun tape(): TapeItem =
        TapeItem(TapeShape(TapeMode.STRAIGHT, listOf(Pt(0.0, 0.0), Pt(12.0, 0.0)), 12.0), InkPalette.DEFAULT)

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

    @Test fun canvasRoundTripsLayersActiveLayerAndItemLayers() {
        val doc = InfiniteDocument()
        doc.layers.layers.clear()
        doc.layers.layers.addAll(listOf(Layer(0, "Base"), Layer(1, "Hidden", visible = false), Layer(2, "Locked", locked = true)))
        doc.layers.active = 2
        val a = stroke(0)
        val b = stroke(2, Tool.HIGHLIGHTER)
        val t = tape()
        doc.addAll(listOf(a, b, t))

        val out = ByteArrayOutputStream().also { canvasCodec.write(doc, it) }.toByteArray()
        val manifest = manifestOf(out)
        assertTrue(manifest.contains("\"layers\""))
        assertTrue(manifest.contains("\"active_layer\":2"))
        assertTrue(manifest.contains("\"name\":\"Hidden\""))
        assertTrue(manifest.contains("\"layer\":2"))

        val back = canvasCodec.read(ByteArrayInputStream(out))
        assertEquals(listOf(Layer(0, "Base"), Layer(1, "Hidden", visible = false), Layer(2, "Locked", locked = true)), back.layers.layers)
        assertEquals(2, back.layers.active)
        assertEquals(listOf(0, 2, 0), back.items.map { it.layer })
        assertTrue(back.items[2] is TapeItem)
    }

    @Test fun pagedNoteRoundTripsLayersAcrossPages() {
        val doc = Document()
        doc.layers.layers.clear()
        doc.layers.layers.addAll(listOf(Layer(0, "Base"), Layer(1, "Annotations")))
        doc.layers.active = 1
        val p1 = Page(400.0, 600.0)
        val p2 = Page(400.0, 600.0)
        val base = stroke(0)
        val note = stroke(1, Tool.HIGHLIGHTER)
        val shape = ShapeItem(ShapeKind.RECTANGLE, Pt(10.0, 10.0), Pt(50.0, 50.0), com.xnotes.core.model.Rgba(0, 0, 0, 255)).apply { layer = 1 }
        val t = tape()
        p1.items.addAll(listOf(base, shape, note, t))
        p2.items.add(stroke(0))
        doc.pages.addAll(listOf(p1, p2))

        val out = ByteArrayOutputStream().also { noteCodec.write(doc, it) }.toByteArray()
        val manifest = manifestOf(out)
        assertTrue(manifest.contains("\"layers\""))
        assertTrue(manifest.contains("\"active_layer\":1"))
        // Paged items grouped by layer on read: base, note, shape, tape; order inside a layer stays.
        val back = noteCodec.read(ByteArrayInputStream(out))
        assertEquals(listOf(Layer(0, "Base"), Layer(1, "Annotations")), back.layers.layers)
        assertEquals(1, back.layers.active)
        assertEquals(listOf(0, 1, 1, 0), back.pages[0].items.map { it.layer })
        assertTrue(back.pages[0].items[0] is Stroke)
        assertTrue(back.pages[0].items[1] is ShapeItem)
        assertTrue(back.pages[0].items[2] is Stroke)
        assertTrue(back.pages[0].items[3] is TapeItem)
        assertEquals(0, back.pages[1].items.single().layer)
    }

    @Test fun defaultSingleLayerFilesWriteNoLayerKeysAndReadAsDefault() {
        val canvas = InfiniteDocument().apply { add(stroke(0)) }
        val canvasBytes = ByteArrayOutputStream().also { canvasCodec.write(canvas, it) }.toByteArray()
        assertFalse(manifestOf(canvasBytes).contains("\"layers\""))
        assertFalse(manifestOf(canvasBytes).contains("\"layer\""))
        val canvasBack = canvasCodec.read(ByteArrayInputStream(canvasBytes))
        assertTrue(canvasBack.layers.isDefault)

        val doc = Document().apply { pages.add(Page(400.0, 600.0).also { it.items.add(stroke(0)) }) }
        val noteBytes = ByteArrayOutputStream().also { noteCodec.write(doc, it) }.toByteArray()
        assertFalse(manifestOf(noteBytes).contains("\"layers\""))
        assertFalse(manifestOf(noteBytes).contains("\"layer\""))
        val noteBack = noteCodec.read(ByteArrayInputStream(noteBytes))
        assertTrue(noteBack.layers.isDefault)
    }
}
