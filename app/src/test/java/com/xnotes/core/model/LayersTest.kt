package com.xnotes.core.model

import com.xnotes.core.FakeTextMeasurer
import com.xnotes.core.geometry.Pt
import com.xnotes.core.geometry.Rect
import com.xnotes.core.tools.Tool
import com.xnotes.core.tools.ToolConfig
import com.xnotes.core.stroke.Sample
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class LayersTest {
    private fun stroke(layer: Int = 0, x: Double = 0.0): Stroke =
        Stroke(Tool.PEN, ToolConfig(), mutableListOf(Sample(x, 0.0, 1.0))).apply { this.layer = layer }

    private fun tape(): TapeItem =
        TapeItem(TapeShape(TapeMode.STRAIGHT, listOf(Pt(0.0, 0.0), Pt(10.0, 0.0)), 10.0), com.xnotes.core.tools.InkPalette.DEFAULT)

    @Test fun defaultStackHasOneOpenLayerAndKeepsOldOrder() {
        val stack = LayerStack()
        assertTrue(stack.isDefault)
        assertEquals(0, stack.active)
        val s = stroke()
        val t = tape()
        val s2 = stroke(x = 5.0)
        val items = listOf(s, t, s2)
        assertTrue(stack.inOrder(items))
        assertEquals(items, stack.sorted(items))
        // On a single-layer document, new ink still appends after a recording/tape as it always did.
        assertEquals(3, stack.slotFor(items, stroke(x = 9.0)))
        assertTrue(stack.shows(s2))
        assertTrue(stack.editable(s2))
        assertTrue(stack.reaches(s2, allLayers = false))
    }

    @Test fun multipleLayersGroupItemsInLayerOrderWithLayerlessOnTop() {
        val stack = LayerStack(listOf(Layer(0, "Base"), Layer(1, "Ink"), Layer(2, "Notes")))
        assertFalse(stack.isDefault)
        val a = stroke(0)
        val c = stroke(2)
        val b = stroke(1)
        val t = tape()
        val out = stack.sorted(listOf(t, c, b, a))
        assertEquals(listOf(a, b, c, t), out)
        assertTrue(stack.inOrder(out))
        // New ink on layer 1 goes above layer 1's items, below layer 2's and tape/audio.
        val newInk = stroke(1)
        val at = stack.slotFor(listOf(a, b, c, t), newInk)
        assertEquals(2, at)
        // Top of the bottom layer goes above layer 0 only.
        assertEquals(1, stack.slotFor(listOf(a, b, c, t), stroke(0)))
        // Top layer goes below layerless items.
        assertEquals(3, stack.slotFor(listOf(a, b, c, t), stroke(2)))
    }

    @Test fun visibilityAndLockControlShowingAndLanding() {
        val stack = LayerStack(listOf(
            Layer(0, "Base"),
            Layer(1, "Hidden", visible = false),
            Layer(2, "Locked", locked = true),
            Layer(3, "Top"),
        ))
        stack.active = 1
        assertFalse(stack.shows(stroke(1)))
        assertFalse(stack.open(1))
        // Hidden active layer: new content lands on the topmost open layer instead.
        assertEquals(3, stack.landing())
        assertTrue(stack.open(3))
        assertFalse(stack.open(2))
        assertFalse(stack.editable(stroke(2).apply { locked = true }))
        assertFalse(stack.editable(stroke(1)))
        assertTrue(stack.editable(stroke(0)))
        stack.active = 2
        assertEquals(3, stack.landing())
        // Locking/hiding the only open layer blocks creation.
        for (i in stack.layers.indices) stack.layers[i] = stack.layers[i].copy(locked = true)
        assertFalse(stack.open(stack.landing()))
    }

    @Test fun undoLayersRestoresStackIncludingActive() {
        val stack = LayerStack(listOf(Layer(0), Layer(1, "Second")))
        stack.active = 1
        val copy = stack.copy()
        stack.layers.removeAll { it.id == 1 }
        stack.active = 0
        assertFalse(stack.layers.any { it.id == 1 })
        stack.restore(copy)
        assertEquals(copy.layers, stack.layers)
        assertEquals(1, stack.active)
    }

    @Test fun paperImagesStayAtTheBottomAndVisibleEvenWhenTheirLayerIsHidden() {
        val stack = LayerStack(listOf(Layer(0, visible = false), Layer(1)))
        val paperFile = java.io.File.createTempFile("paper", ".png").apply { writeBytes(byteArrayOf(1, 2, 3)); deleteOnExit() }
        val paper = ImageItem(ImageData(paperFile, 10, 10), Rect(0.0, 0.0, 10.0, 10.0)).apply { this.paper = true; layer = 0 }
        assertTrue(stack.shows(paper))
        val a = stroke(1)
        assertTrue(!stack.inOrder(listOf(a, paper)))
        val sorted = stack.sorted(listOf(a, paper))
        assertEquals(listOf(paper, a), sorted)
        assertTrue(stack.inOrder(sorted))
    }

    @Test fun hiddenLayersAreSkippedByCanvasQueriesAndBounds() {
        val doc = com.xnotes.core.infinite.InfiniteDocument()
        doc.layers.layers.clear()
        doc.layers.layers.addAll(listOf(Layer(0, "Base"), Layer(1, "Hidden", visible = false), Layer(2, "Top")))
        val hidden = stroke(1, 1000.0)
        val shown = stroke(2, 0.0)
        doc.add(shown)
        doc.add(hidden)
        val all = Rect(-1000.0, -1000.0, 4000.0, 2000.0)
        assertEquals(listOf<CanvasItem>(shown), doc.itemsIn(all))
        assertEquals(listOf<CanvasItem>(shown), doc.itemsInUnsorted(all))
        assertEquals(shown.paintBounds(), doc.contentBounds())
        doc.layers.layers[1] = doc.layers.layers[1].copy(visible = true)
        assertTrue(doc.itemsIn(all).contains(hidden))
        assertTrue(doc.itemsInUnsorted(all).contains(hidden))
        assertTrue(doc.contentBounds()!!.right >= hidden.paintBounds().right)
    }

    @Test fun deepCopyKeepsEachItemsLayer() {
        val items = listOf(stroke(2), ShapeItem(com.xnotes.core.shapes.ShapeKind.RECTANGLE, Pt(0.0, 0.0), Pt(5.0, 5.0), com.xnotes.core.model.Rgba(0, 0, 0, 255)).apply { layer = 3 })
        val copies = items.deepCopyAll(FakeTextMeasurer())
        assertEquals(listOf(2, 3), copies.map { it.layer })
    }
}
