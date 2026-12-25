package com.xnotes.core.model

import com.xnotes.core.FakeRenderer
import com.xnotes.core.FakeTextMeasurer
import com.xnotes.core.geometry.Pt
import com.xnotes.core.pal.FontFace
import com.xnotes.core.history.RestyleBox
import com.xnotes.core.pal.HAlign
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotSame
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Fork-compatible text-box coverage. Upstream 0.9.11's rich-flow box tests need a different model;
 * these keep the same regression surface for the plain-text boxes this branch still ships, so the
 * upstream test file can be carried forward without dropping its intent.
 */
class TextBoxTest {
    private val m = FakeTextMeasurer()

    private fun box(text: String = "hello", width: Double = 300.0, height: Double = 0.0) =
        TextItem(
            pos = Pt(100.0, 100.0),
            width = width,
            height = height,
            text = text,
            rgba = Rgba(0, 0, 0, 255),
            pointSize = 10.0,
            face = FontFace.SANS,
            measurer = m,
        )

    @Test fun anEmptyBoxStillStandsOneLineTall() {
        val t = box("")
        assertEquals(m.lineHeight(t.font), t.contentHeight(), 1e-9)
        assertEquals(Pt(100.0, 100.0), Pt(t.bounds().left, t.bounds().top))
    }

    @Test fun aReservedHeightIsHonouredButContentNeverClips() {
        val short = box("a", height = 500.0)
        assertEquals(500.0, short.bounds().h, 1e-9)

        val tall = box("one\ntwo\nthree", height = 1.0)
        assertEquals(3 * m.lineHeight(tall.font), tall.bounds().h, 1e-9)
        assertTrue(tall.bounds().h > 1.0)
    }

    @Test fun wrappingWidthAndContentHeightFollowTheText() {
        val t = box("one\ntwo")
        val before = t.contentHeight()
        t.width = 120.0
        t.text = "one\ntwo\nthree"
        assertEquals(120.0, t.width, 1e-9)
        assertTrue(t.contentHeight() > before)
    }

    @Test fun aStyleSnapshotRestoresEveryDecoration() {
        val t = box()
        val style = TextStyle.of(t)
        t.rgba = Rgba(255, 0, 0, 255)
        t.pointSize = 24.0
        t.face = FontFace.MONO
        t.bold = true
        t.underline = true
        t.align = HAlign.RIGHT

        style.applyTo(t)
        assertEquals(Rgba(0, 0, 0, 255), t.rgba)
        assertEquals(10.0, t.pointSize, 1e-9)
        assertEquals(FontFace.SANS, t.face)
        assertEquals(false, t.bold)
        assertEquals(false, t.underline)
        assertEquals(HAlign.LEFT, t.align)
    }

    @Test fun aBareBoxPaintsNoFrame() {
        val r = FakeRenderer()
        box("x").paint(r)
        assertFalse(r.ops.contains("fillRect"))
        assertFalse(r.ops.contains("strokeRect"))
        assertFalse(r.ops.contains("fillPolygon"))
        assertFalse(r.ops.contains("strokePolygon"))
    }

    @Test fun fillAndBorderPaintUnderTheText() {
        val t = box("x")
        t.box = BoxStyle(fill = Rgba(255, 255, 0), border = Rgba(0, 0, 0), borderWidth = 2.0)
        val r = FakeRenderer()
        t.paint(r)
        val fill = r.ops.indexOf("fillRect")
        val stroke = r.ops.indexOf("strokeRect")
        val text = r.ops.indexOf("drawText")
        assertTrue(fill in 0 until text)
        assertTrue(stroke in 0 until text)
        assertEquals(t.bounds().outset(1.0), t.paintBounds())
    }

    @Test fun roundedCornersPaintAsAPolygon() {
        val t = box("x")
        t.box = BoxStyle(fill = Rgba(255, 255, 0), border = Rgba(0, 0, 0), borderWidth = 1.0, corner = 6.0)
        val r = FakeRenderer()
        t.paint(r)
        assertTrue(r.ops.contains("fillPolygon"))
        assertTrue(r.ops.contains("strokePolygon"))
        val ring = TextItem.roundedRect(t.bounds(), 6.0)
        assertTrue(ring.all { t.bounds().outset(1e-6).contains(it) })
    }

    @Test fun aBorderWithNoThicknessIsNoBorder() {
        val t = box("x")
        t.box = BoxStyle(border = Rgba(0, 0, 0), borderWidth = 0.0)
        val r = FakeRenderer()
        t.paint(r)
        assertFalse(r.ops.contains("strokeRect"))
        assertEquals(t.bounds(), t.paintBounds())
    }

    @Test fun aCopyKeepsItsOwnFrame() {
        val t = box("one")
        t.box = BoxStyle(fill = Rgba(1, 2, 3), border = Rgba(4, 5, 6), borderWidth = 2.0, corner = 4.0)
        val c = t.deepCopy(m) as TextItem
        assertNotSame(t, c)
        assertEquals(t.box, c.box)
    }

    @Test fun restylingTheFrameUndoesAndRedoesAsOneStep() {
        val t = box("x")
        val framed = BoxStyle(fill = Rgba(1, 2, 3), corner = 4.0)
        val cmd = RestyleBox(t, t.box, framed)
        cmd.redo()
        assertEquals(framed, t.box)
        cmd.undo()
        assertEquals(BoxStyle.NONE, t.box)
        cmd.redo()
        assertEquals(framed, t.box)
    }

    @Test fun boxDefaultsAreBareUnlessSet() {
        val d = BoxDefaults()
        assertEquals(BoxStyle.NONE, d.box)
        assertEquals(null, d.color)
        assertEquals(d.face, d.copy().face)
    }

    @Test fun geometryRoundTripKeepsPositionWrapWidthAndReservedHeight() {
        val t = box(height = 40.0)
        val original = t.geometry()
        t.setGeometry(TextHandle(Pt(5.0, 6.0), 77.0, 88.0))
        assertEquals(Pt(5.0, 6.0), t.pos)
        assertEquals(77.0, t.width, 1e-9)
        assertEquals(88.0, t.height, 1e-9)
        t.setGeometry(original)
        assertEquals(Pt(100.0, 100.0), t.pos)
        assertEquals(300.0, t.width, 1e-9)
        assertEquals(40.0, t.height, 1e-9)
    }
}
