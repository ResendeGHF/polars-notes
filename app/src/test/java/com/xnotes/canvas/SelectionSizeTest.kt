package com.xnotes.canvas

import com.xnotes.core.FakeSurfaceFactory
import com.xnotes.core.FakeTextMeasurer
import com.xnotes.core.geometry.Pt
import com.xnotes.core.geometry.Rect
import com.xnotes.core.history.History
import com.xnotes.core.model.ConnectorEnd
import com.xnotes.core.model.ConnectorItem
import com.xnotes.core.model.Document
import com.xnotes.core.model.ImageData
import com.xnotes.core.model.ImageItem
import com.xnotes.core.model.Page
import com.xnotes.core.model.Rgba
import com.xnotes.core.model.Routing
import com.xnotes.core.model.ShapeItem
import com.xnotes.core.model.Stroke
import com.xnotes.core.model.applySelectionTransform
import com.xnotes.core.shapes.ShapeKind
import com.xnotes.core.stroke.Sample
import com.xnotes.core.tools.Tool
import com.xnotes.core.tools.ToolDefaults
import com.xnotes.ui.theme.Palette
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/** The selection bar's Size and Lock actions for strokes, images and shapes on a paged note. */
class SelectionSizeTest {

    private class Fixture(
        val state: CanvasState,
        val controller: InteractionController,
        val history: History,
    )

    private fun setup(vararg items: com.xnotes.core.model.CanvasItem): Fixture {
        val doc = Document(mutableListOf(Page(600.0, 900.0, items.toMutableList())))
        val state = CanvasState(doc, FakeSurfaceFactory(), Palette.DEFAULT).apply {
            viewportW = 800
            viewportH = 1000
            relayout()
        }
        val history = History()
        return Fixture(state, InteractionController(state, history, FakeTextMeasurer(), requestRender = {}), history)
    }

    private fun image(): ImageItem =
        ImageItem(ImageData(File("none"), 10, 10), Rect(10.0, 20.0, 100.0, 50.0))

    private fun shape(): ShapeItem =
        ShapeItem(ShapeKind.RECTANGLE, Pt(0.0, 0.0), Pt(100.0, 50.0), Rgba(0, 0, 0, 255), 3.0)

    private fun stroke(): Stroke =
        Stroke(Tool.PEN, ToolDefaults.configFor(Tool.PEN), mutableListOf(Sample(0.0, 0.0, 1.0), Sample(100.0, 0.0, 1.0)))

    @Test fun anImageReportsItsExactSizeAndResizesAboutItsCentreUndoably() {
        val img = image()
        val f = setup(img)
        f.controller.selectSingle(0, img)
        assertEquals(100.0, f.controller.selectionSize()!!.first, 1e-9)
        assertEquals(50.0, f.controller.selectionSize()!!.second, 1e-9)

        f.controller.resizeSelection(200.0, 100.0)
        assertEquals(200.0, img.rect.w, 1e-9)
        assertEquals(100.0, img.rect.h, 1e-9)
        assertEquals(Pt(60.0, 45.0), img.rect.center)
        assertTrue(f.history.canUndo)

        f.history.undo()
        assertEquals(Rect(10.0, 20.0, 100.0, 50.0), img.rect)
    }

    @Test fun aShapeReportsItsExactFrameAndResizesUndoably() {
        val box = shape()
        val f = setup(box)
        f.controller.selectSingle(0, box)
        assertEquals(100.0, f.controller.selectionSize()!!.first, 1e-9)
        assertEquals(50.0, f.controller.selectionSize()!!.second, 1e-9)

        f.controller.resizeSelection(50.0, 25.0)
        assertEquals(50.0, box.box.w, 1e-9)
        assertEquals(25.0, box.box.h, 1e-9)
        assertEquals("a single shape keeps its outline width", 3.0, box.strokeWidth, 1e-9)

        f.history.undo()
        assertEquals(100.0, box.box.w, 1e-9)
        assertEquals(50.0, box.box.h, 1e-9)
    }

    @Test fun aStrokeReportsItsSizeAndResizesUndoably() {
        val ink = stroke()
        val f = setup(ink)
        f.controller.selectSingle(0, ink)
        val before = f.controller.selectionSize()
        assertNotNull(before)
        assertEquals(100.0, before!!.first, 3.0)
        assertTrue(before.second > 0.0)

        f.controller.resizeSelection(200.0, before.second)
        assertEquals(200.0, ink.bounds().w, 3.0)

        f.history.undo()
        assertEquals(100.0, ink.bounds().w, 3.0)
    }

    @Test fun aMixedStrokeShapeResizeScalesTheShapeWidthLikeTheStroke() {
        val shape = shape()
        val ink = stroke()
        assertTrue(com.xnotes.core.model.isMixedSelection(listOf(shape, ink)))
        assertTrue(!com.xnotes.core.model.isMixedSelection(listOf(shape)))
        val t = com.xnotes.core.geometry.Affine.scaleAbout(Pt(0.0, 0.0), 2.0, 2.0)
        shape.applySelectionTransform(t, mixed = false)
        assertEquals("a shape on its own keeps its line width", 3.0, shape.strokeWidth, 1e-9)
        shape.applySelectionTransform(t, mixed = true)
        assertEquals("mixed with ink, the shape's line width scales too", 6.0, shape.strokeWidth, 1e-9)
    }

    @Test fun lockPinsStrokesImagesAndShapesAndUndoUnlocksThem() {
        for (item in listOf(stroke(), image(), shape())) {
            val f = setup(item)
            f.controller.selectSingle(0, item)
            f.controller.lockSelection()
            assertTrue(item.locked)
            assertNull(f.controller.singleSelectedItem())
            f.history.undo()
            assertTrue(!item.locked)
        }
    }

    @Test fun aLoneConnectorHasNoSizeOption() {
        val c = ConnectorItem(
            Routing.STRAIGHT, ConnectorEnd(Pt(0.0, 0.0)), ConnectorEnd(Pt(50.0, 50.0)), Rgba(0, 0, 0, 255),
        )
        val f = setup(c)
        f.controller.selectSingle(0, c)
        assertNull(f.controller.selectionSize())
    }
}
