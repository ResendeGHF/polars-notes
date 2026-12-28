package com.xnotes.core.model

import com.xnotes.core.geometry.Pt
import com.xnotes.core.geometry.Rect
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** The Math Studio instance badge uses symmetric margins and a centered glyph. */
class MathStudioInstanceIconTest {
    private val box = Rect(10.0, 20.0, MathStudioInstanceItem.ICON_SIZE, MathStudioInstanceItem.ICON_SIZE)

    @Test fun badgeBodyHasEvenMarginsOnAllSides() {
        val body = MathStudioInstanceItem.bodyRect(box)
        assertEquals(body.left - box.left, box.right - body.right, 1e-9)
        assertEquals(body.top - box.top, box.bottom - body.bottom, 1e-9)
        assertEquals(MathStudioInstanceItem.ICON_INSET, body.left - box.left, 1e-9)
        val outline = MathStudioInstanceItem.bodyOutline(box)
        assertEquals(box.center.x, (outline.minOf { it.x } + outline.maxOf { it.x }) / 2.0, 1e-6)
        assertEquals(box.center.y, (outline.minOf { it.y } + outline.maxOf { it.y }) / 2.0, 1e-6)
        // Every outline point stays inside the item box with the shadow room still available below.
        assertTrue(outline.all { it.x >= box.left && it.x <= box.right })
        assertTrue(outline.all { it.y >= box.top && it.y <= box.bottom - MathStudioInstanceItem.ICON_SHADOW_DY })
    }

    @Test fun outlineIsSymmetric() {
        val outline = MathStudioInstanceItem.bodyOutline(box)
        fun contains(x: Double, y: Double): Boolean = outline.any { kotlin.math.abs(it.x - x) < 1e-6 && kotlin.math.abs(it.y - y) < 1e-6 }
        for (p in outline) {
            assertTrue("mirror X missing for $p", contains(2 * box.center.x - p.x, p.y))
            assertTrue("mirror Y missing for $p", contains(p.x, 2 * box.center.y - p.y))
        }
    }

    @Test fun calculatorGlyphIsCenteredAndHorizontallySymmetric() {
        val body = MathStudioInstanceItem.bodyRect(box)
        val display = MathStudioInstanceItem.displayRect(box)
        val keys = MathStudioInstanceItem.keyRects(box)
        assertEquals(9, keys.size)
        assertEquals(body.center.x, display.center.x, 1e-9)
        // Whole glyph block (display top to last keypad row bottom) is vertically centered.
        val top = display.top
        val bottom = keys.maxOf { it.bottom }
        assertEquals(body.center.y, (top + bottom) / 2.0, 1e-9)
        // Columns and rows are evenly spaced and share the display's width.
        assertEquals(display.left, keys.minOf { it.left }, 1e-9)
        assertEquals(display.right, keys.maxOf { it.right }, 1e-9)
        val xs = keys.map { it.left }.distinct().sorted()
        val ys = keys.map { it.top }.distinct().sorted()
        assertEquals(3, xs.size)
        assertEquals(3, ys.size)
        assertEquals(xs[1] - xs[0], xs[2] - xs[1], 1e-9)
        assertEquals(ys[1] - ys[0], ys[2] - ys[1], 1e-9)
        assertTrue(keys.all { it.left >= body.left && it.right <= body.right && it.top >= body.top && it.bottom <= body.bottom })
        // All keys have identical size and rounded corners stay within the badge.
        assertTrue(keys.all { kotlin.math.abs(it.w - MathStudioInstanceItem.KEY_SIZE) < 1e-9 })
    }

    @Test fun glyphContrastChoosesReadableInkForEachPaletteColour() {
        val yellow = MathStudioInstanceItem(box, color = MathStudioInstanceItem.PALETTE[3])
        val blue = MathStudioInstanceItem(box, color = MathStudioInstanceItem.DEFAULT_COLOR)
        assertEquals(MathStudioInstanceItem.INK_ON_LIGHT, yellow.textColor())
        assertEquals(MathStudioInstanceItem.INK_ON_DARK, blue.textColor())
        // Green and orange are light enough that dark ink is clearer than white.
        assertEquals(MathStudioInstanceItem.INK_ON_LIGHT, MathStudioInstanceItem(box, color = MathStudioInstanceItem.PALETTE[1]).textColor())
        assertEquals(MathStudioInstanceItem.INK_ON_LIGHT, MathStudioInstanceItem(box, color = MathStudioInstanceItem.PALETTE[5]).textColor())
    }

    @Test fun captionUsesLargeBoldInkOnOpaquePlateWithBorder() {
        assertTrue(MathStudioInstanceItem.LABEL_POINT_SIZE >= 10.0)
        assertTrue(MathStudioInstanceItem.LABEL_HEIGHT >= 26.0)
        assertTrue(MathStudioInstanceItem.LABEL_WIDTH >= 180.0)
        for (color in MathStudioInstanceItem.PALETTE) {
            val item = MathStudioInstanceItem(box, name = "Projectile Motion", color = color)
            val layout = item.labelLayout { text, font -> text.length * font.pointSize * 0.6 }!!
            assertTrue("caption should be bold", layout.font.bold)
            assertEquals(255, item.labelPlateColor().a)
            assertEquals(255, item.labelColor().a)
            assertEquals(item.textColor(), item.labelColor())
            assertEquals(item.paperColor(), item.labelPlateColor())
            assertEquals(item.borderColor(), item.labelBorderColor())
            val label = item.labelRect()!!
            assertEquals(MathStudioInstanceItem.LABEL_WIDTH, label.w, 1e-9)
            assertEquals(MathStudioInstanceItem.LABEL_HEIGHT, label.h, 1e-9)
            val top = MathStudioInstanceItem.labelTextTop(label, 20.0)
            assertEquals(label.center.y - 10.0, top, 1e-9)
        }
    }

    @Test fun labelBoundsCoverTheFullCaptionAndFollowMoves() {
        val item = MathStudioInstanceItem(box, name = "Projectile Motion")
        val label = item.labelRect()!!
        assertTrue(label.w >= 100.0)
        val bounds = item.paintBounds()
        assertTrue(bounds.left <= label.left && bounds.right >= label.right)
        assertTrue(bounds.top <= label.top && bounds.bottom >= label.bottom)
        val moved = MathStudioInstanceItem(Rect(200.0, 300.0, MathStudioInstanceItem.ICON_SIZE, MathStudioInstanceItem.ICON_SIZE), "Projectile Motion")
        assertTrue(moved.paintBounds().right > item.paintBounds().right + 100.0)
        val unnamed = MathStudioInstanceItem(box, name = MathStudioInstanceItem.DEFAULT_NAME)
        assertEquals(null, unnamed.labelRect())
        assertTrue(unnamed.paintBounds().w < item.paintBounds().w)
    }

    @Test fun labelLayoutFitsLongNamesAndPreservesShortOnes() {
        val item = MathStudioInstanceItem(box, name = "Damped Oscillation")
        val short = item.labelLayout { text, font -> text.length * font.pointSize * 0.9 }!!
        assertEquals("Damped Oscillation", short.text)
        val long = MathStudioInstanceItem(box, name = "A very long Math Studio instance name that must fit")
        val layout = long.labelLayout { text, font -> text.length * font.pointSize * 0.9 }!!
        assertTrue(layout.text.endsWith("…"))
        assertTrue(layout.text.length * layout.font.pointSize * 0.9 <= MathStudioInstanceItem.LABEL_WIDTH)
    }

    @Test fun paletteColorsRoundTripAndHaveUniqueNames() {
        assertEquals(MathStudioInstanceItem.PALETTE.size, MathStudioInstanceItem.COLOR_NAMES.size)
        assertEquals(MathStudioInstanceItem.COLOR_NAMES.size, MathStudioInstanceItem.COLOR_NAMES.toSet().size)
        for ((index, color) in MathStudioInstanceItem.PALETTE.withIndex()) {
            assertEquals(index, MathStudioInstanceItem.colorIndex(color))
            assertEquals(index, MathStudioInstanceItem.colorIndex(color.withAlpha(180)))
        }
    }
}
