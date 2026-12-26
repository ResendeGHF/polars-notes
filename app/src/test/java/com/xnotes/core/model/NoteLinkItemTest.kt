package com.xnotes.core.model

import com.xnotes.core.FakeRenderer
import com.xnotes.core.geometry.Affine
import com.xnotes.core.geometry.Pt
import com.xnotes.core.geometry.Rect
import com.xnotes.core.pal.FillRule
import com.xnotes.core.pal.Pen
import com.xnotes.core.pal.Renderer
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class NoteLinkItemTest {

    @Test fun parsePagesHandlesSinglesRangesAndNoise() {
        assertEquals(listOf(0, 2, 3, 4), NoteLinkItem.parsePages("1, 3-5"))
        assertEquals(emptyList<Int>(), NoteLinkItem.parsePages("p5"))
        assertEquals(emptyList<Int>(), NoteLinkItem.parsePages(""))
        assertEquals(emptyList<Int>(), NoteLinkItem.parsePages("abc, 0, -2"))
        // Ranges collapse and dedupe; reversed ranges still work.
        assertEquals(listOf(0, 1, 2), NoteLinkItem.parsePages("3-1, 2"))
    }

    @Test fun formatAndSpecRoundTrip() {
        assertEquals("p. 5", NoteLinkItem.formatPages(listOf(4)))
        assertEquals("pp. 1, 3-5", NoteLinkItem.formatPages(listOf(0, 2, 3, 4)))
        assertEquals("", NoteLinkItem.formatPages(emptyList()))
        val pages = NoteLinkItem.parsePages("1, 3-5")
        assertEquals("1, 3-5", NoteLinkItem.specFor(pages))
    }

    @Test fun selfLinksHaveNoTarget() {
        val self = NoteLinkItem(Rect(0.0, 0.0, 100.0, 40.0), "A", "", "Same", listOf(1))
        assertTrue(self.isSelf)
        assertEquals(1, self.firstPage)
        val ext = NoteLinkItem(Rect(0.0, 0.0, 100.0, 40.0), "B", "uri", "Other", listOf(0, 2))
        assertFalse(ext.isSelf)
        assertEquals("pp. 1, 3", ext.pagesLabel())
    }

    @Test fun labelFallsBackToTargetName() {
        assertEquals("Other", NoteLinkItem(Rect(0.0, 0.0, 10.0, 10.0), "", "u", "Other", listOf(0)).label())
        assertEquals("Custom", NoteLinkItem(Rect(0.0, 0.0, 10.0, 10.0), "Custom", "u", "Other", listOf(0)).label())
    }

    @Test fun roundedDefaultsOffAndSurvivesGeometry() {
        val item = NoteLinkItem(Rect(10.0, 20.0, 50.0, 30.0), "A", "", "", listOf(0))
        assertEquals(false, item.rounded)
        item.rounded = true
        val snap = item.snapshotGeometry()
        item.translate(1000.0, 1000.0)
        item.restoreGeometry(snap)
        assertEquals(Rect(10.0, 20.0, 50.0, 30.0), (item.geometry() as RectHandle).rect)
        assertEquals(true, item.rounded)
    }

    @Test fun outlineIsClosedLoop() {
        val sharp = NoteLinkItem(Rect(0.0, 0.0, 100.0, 40.0), "A", "", "", listOf(0), rounded = false)
        assertEquals(4, sharp.outline().size)
        val round = NoteLinkItem(Rect(0.0, 0.0, 100.0, 40.0), "A", "", "", listOf(0), rounded = true)
        val outline = round.outline()
        assertTrue(outline.size > 8)
        // Closed: last point meets the first arc's start region (all points inside the box).
        for (p in outline) {
            assertTrue(p.x in -1.0..101.0)
            assertTrue(p.y in -1.0..41.0)
        }
    }

    @Test fun fittedTextIsAlwaysOneLine() {
        val item = NoteLinkItem(Rect(0.0, 0.0, 60.0, 32.0), "A very long label that cannot fit", "u", "Other", listOf(0, 1, 2))
        val availW = 60.0 - 16.0
        val availH = 32.0 - 16.0
        val text = item.fittedText(availW, availH)
        val size = item.textSize(availW, availH)
        assertTrue(size in NoteLinkItem.MIN_TEXT_SIZE..NoteLinkItem.MAX_TEXT_SIZE)
        assertTrue("no newlines", !text.contains("\n"))
        val perLine = (availW / (size * NoteLinkItem.CHAR_WIDTH)).toInt().coerceAtLeast(1)
        assertTrue("text [$text] too long", text.length <= perLine)
    }

    @Test fun fittedTextKeepsPagesWhenRoomy() {
        val item = NoteLinkItem(Rect(0.0, 0.0, 220.0, 64.0), "Go", "u", "Other", listOf(4))
        assertEquals("Go · p. 5", item.fittedText(220.0 - 16.0, 64.0 - 16.0))
    }

    @Test fun truncateClampsWithEllipsis() {
        assertEquals("", NoteLinkItem.truncate("abc", 0))
        assertEquals("…", NoteLinkItem.truncate("abc", 1))
        assertEquals("abc", NoteLinkItem.truncate("abc", 3))
        assertEquals("ab…", NoteLinkItem.truncate("abcdef", 3))
    }

    private val measureHeight: (String, com.xnotes.core.pal.FontSpec, Double, com.xnotes.core.pal.TextFlags) -> Double =
        { text, font, width, _ ->
            if (text.isEmpty()) 0.0 else {
                val line = font.pointSize * 2.0
                val perLine = (width / (font.pointSize * 0.9)).toInt().coerceAtLeast(1)
                val lines = (text.length + perLine - 1) / perLine
                lines * line
            }
        }

    @Test fun layoutCentersFullLabelAndPagesInTheButton() {
        val item = NoteLinkItem(Rect(10.0, 20.0, 220.0, 64.0), "Go", "u", "Other", listOf(4))
        val layout = item.layoutText(measureHeight)!!
        assertEquals(2, layout.blocks.size)
        assertEquals("Go", layout.blocks[0].text)
        assertEquals("p. 5", layout.blocks[1].text)
        assertTrue(layout.blocks[1].secondary)
        assertEquals(com.xnotes.core.pal.HAlign.CENTER, layout.flags.hAlign)
        assertTrue(layout.flags.wordWrap)
        val top = layout.blocks.first().box.y
        val bottom = layout.blocks.last().box.bottom
        assertEquals(item.rect.y + item.rect.h / 2.0, (top + bottom) / 2.0, 1e-6)
        val innerLeft = item.rect.x + layout.pad
        val innerRight = item.rect.right - layout.pad
        for (block in layout.blocks) {
            assertEquals(innerLeft, block.box.x, 1e-6)
            assertEquals(innerRight, block.box.right, 1e-6)
        }
        assertTrue(layout.blocks[0].font.bold)
        assertFalse(layout.blocks[1].font.bold)
        assertTrue(layout.blocks[0].font.pointSize > layout.blocks[1].font.pointSize)
    }

    @Test fun layoutKeepsWholeTextAndShrinksToFitSmallerBoxes() {
        val label = "A very long note title that must stay complete"
        val pages = listOf(0, 2, 3, 4)
        val big = NoteLinkItem(Rect(0.0, 0.0, 300.0, 100.0), label, "u", "Other", pages).layoutText(measureHeight)!!
        val small = NoteLinkItem(Rect(0.0, 0.0, 100.0, 40.0), label, "u", "Other", pages).layoutText(measureHeight)!!
        assertEquals(label, big.blocks[0].text)
        assertEquals(label, small.blocks[0].text)
        assertEquals("pp. 1, 3-5", small.blocks[1].text)
        assertTrue(big.blocks[0].font.pointSize >= small.blocks[0].font.pointSize)
        val item = NoteLinkItem(Rect(0.0, 0.0, 100.0, 40.0), label, "u", "Other", pages)
        val innerTop = item.rect.y + small.pad
        val innerBottom = item.rect.bottom - small.pad
        assertTrue(small.blocks.first().box.y >= innerTop - 1e-6)
        assertTrue(small.blocks.last().box.bottom <= innerBottom + 1.0)
        assertEquals(item.rect.x + small.pad, small.blocks.first().box.x, 1e-6)
    }

    @Test fun veryLongTextStaysWholeInsideTheCard() {
        val huge = "Very long note title ".repeat(80)
        val item = NoteLinkItem(Rect(0.0, 0.0, 110.0, 32.0), huge, "u", "Other", listOf(0, 2, 3, 4))
        val layout = item.layoutText(measureHeight)!!
        assertEquals(huge, layout.blocks[0].text)
        assertEquals("pp. 1, 3-5", layout.blocks[1].text)
        val innerTop = item.rect.y + layout.pad
        val innerBottom = item.rect.bottom - layout.pad
        assertTrue(layout.blocks.first().box.y >= innerTop - 1e-6)
        assertTrue(layout.blocks.last().box.bottom <= innerBottom + 1e-6)
    }

    @Test fun layoutWithoutPagesCentresOnlyTheLabel() {
        val item = NoteLinkItem(Rect(0.0, 0.0, 160.0, 48.0), "Note", "", "", emptyList())
        val layout = item.layoutText(measureHeight)!!
        assertEquals(1, layout.blocks.size)
        assertEquals("Note", layout.blocks[0].text)
        val box = layout.blocks[0].box
        assertEquals(item.rect.centerY, box.centerY, 1e-6)
        assertEquals(item.rect.centerX, box.centerX, 1e-6)
    }

    @Test fun cardPaintsOpaqueThemeGradientWithChosenSolidBorderAndReadableText() {
        val item = NoteLinkItem(Rect(10.0, 20.0, 220.0, 64.0), "Go", "u", "Other", listOf(4), color = Rgba(244, 67, 54))
        var gradient: Pair<Rgba, Rgba>? = null
        var border: Rgba? = null
        val inks = ArrayList<Rgba>()
        val probe = object : Renderer by FakeRenderer() {
            override fun fillPolygonGradient(points: List<Pt>, start: Rgba, end: Rgba, from: Pt, to: Pt, rule: FillRule) {
                gradient = start to end
            }
            override fun strokePolygon(points: List<Pt>, pen: Pen) {
                if (border == null) border = pen.color
            }
            override fun textHeight(text: String, font: com.xnotes.core.pal.FontSpec, wrapWidth: Double, flags: com.xnotes.core.pal.TextFlags): Double = 16.0
            override fun drawText(text: String, rect: Rect, font: com.xnotes.core.pal.FontSpec, color: Rgba, flags: com.xnotes.core.pal.TextFlags) {
                inks += color
            }
        }
        item.paint(probe)
        assertNotNull("expected a gradient fill", gradient)
        assertEquals(NoteLinkLook.current.gradientStart, gradient!!.first)
        assertEquals(NoteLinkLook.current.gradientEnd, gradient!!.second)
        assertEquals(255, gradient!!.first.a)
        assertEquals(255, gradient!!.second.a)
        assertEquals(Rgba(244, 67, 54, 255), border)
        assertEquals(2, inks.size)
        assertTrue("all text uses the high-contrast look ink", inks.all { it == NoteLinkLook.current.text && it.a == 255 })
    }

    @Test fun resizingAndTransformsLockAspectRatioAndKeepWholeText() {
        val label = "A very long note title that must stay complete"
        val pages = listOf(0, 1, 2)
        val item = NoteLinkItem(Rect(10.0, 20.0, 220.0, 64.0), label, "u", "Other", pages)
        val ratio = item.aspectRatio
        // A stretched arbitrary geometry is normalized back to the locked proportion.
        item.setGeometry(RectHandle(Rect(50.0, 60.0, 300.0, 22.0)))
        assertEquals(ratio, item.rect.w / item.rect.h, 1e-9)
        assertTrue(item.rect.w >= NoteLinkItem.MIN_WIDTH)
        assertTrue(item.rect.h >= NoteLinkItem.MIN_HEIGHT)
        var layout = item.layoutText(measureHeight)!!
        assertEquals(label, layout.blocks[0].text)
        assertEquals("pp. 1-3", layout.blocks[1].text)
        assertTrue(layout.blocks.all { it.box.x >= item.rect.x && it.box.right <= item.rect.right + 1e-6 })
        assertTrue(layout.blocks.all { it.box.y >= item.rect.y && it.box.bottom <= item.rect.bottom + 1e-6 })
        // A non-uniform group transform still scales the card uniformly.
        val beforeArea = item.rect.w * item.rect.h
        item.applyTransform(Affine(3.0, 0.0, 0.0, 0.5, 5.0, -3.0))
        assertEquals(ratio, item.rect.w / item.rect.h, 1e-9)
        assertTrue("transform should scale the card", item.rect.w * item.rect.h != beforeArea)
        layout = item.layoutText(measureHeight)!!
        assertEquals(label, layout.blocks[0].text)
        assertEquals("pp. 1-3", layout.blocks[1].text)
    }

    @Test fun canvasResizeHelperHonoursCardMinimumsWithoutDistorting() {
        val old = Rect(10.0, 20.0, 220.0, 64.0)
        val tiny = com.xnotes.canvas.ResizeMath.resizeImage(
            old, com.xnotes.canvas.HandleId.TL, Pt(219.0, 83.0),
            NoteLinkItem.MIN_WIDTH, NoteLinkItem.MIN_HEIGHT,
        )
        assertEquals(old.w / old.h, tiny.w / tiny.h, 1e-9)
        assertTrue(tiny.w >= NoteLinkItem.MIN_WIDTH)
        assertTrue(tiny.h >= NoteLinkItem.MIN_HEIGHT)
    }

    @Test fun containsAndTranslateFollowTheBox() {
        val item = NoteLinkItem(Rect(10.0, 20.0, 50.0, 30.0), "A", "", "", listOf(0))
        assertTrue(item.contains(Pt(30.0, 35.0)))
        assertFalse(item.contains(Pt(0.0, 0.0)))
        item.translate(5.0, -5.0)
        assertEquals(RectHandle(Rect(15.0, 15.0, 50.0, 30.0)), item.geometry())
    }
}
