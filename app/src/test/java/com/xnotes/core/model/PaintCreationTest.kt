package com.xnotes.core.model

import com.xnotes.paint.PaintReferences
import com.xnotes.paint.RefWeight
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.roundToInt

/** New Painting paper choices and drawing-reference geometry. */
class PaintCreationTest {
    private val screen = 1080 to 2400

    @Test fun paperPresetsIncludeEveryNoteSizeAndEveryProCraftPreset() {
        for (size in PageSize.entries.filter { it != PageSize.CUSTOM }) {
            val id = PaintPapers.fromPageSize(size)
            for (orientation in Orientation.entries) {
                val want = size.pixels(orientation, PaintPapers.DPI)
                val got = PaintPapers.pixels(id, orientation, screen)
                assertEquals("$size $orientation width", want.first.roundToInt(), got.first)
                assertEquals("$size $orientation height", want.second.roundToInt(), got.second)
            }
        }
        assertEquals(2048 to 2048, PaintPapers.pixels(PaintPapers.SQUARE, Orientation.PORTRAIT, screen))
        assertEquals(4096 to 4096, PaintPapers.pixels(PaintPapers.LARGE_SQUARE, Orientation.PORTRAIT, screen))
        assertEquals(4096 to 1714, PaintPapers.pixels(PaintPapers.FOUR_K, Orientation.LANDSCAPE, screen))
        assertEquals(1714 to 4096, PaintPapers.pixels(PaintPapers.FOUR_K, Orientation.PORTRAIT, screen))
        assertEquals(1600 to 2560, PaintPapers.pixels(PaintPapers.SCREEN_SIZE, Orientation.PORTRAIT, screen))
        // ProCraft's 4 × 6 Photo is 6 × 4 inches, Paper 11 × 8.5 inches, Comic 6 × 9.5 inches.
        assertEquals(900 to 600, PaintPapers.pixels(PaintPapers.PHOTO_4X6, Orientation.LANDSCAPE, screen))
        assertEquals(600 to 900, PaintPapers.pixels(PaintPapers.PHOTO_4X6, Orientation.PORTRAIT, screen))
        assertEquals(1650 to 1275, PaintPapers.pixels(PaintPapers.PAPER, Orientation.LANDSCAPE, screen))
        assertEquals(1425 to 900, PaintPapers.pixels(PaintPapers.COMIC, Orientation.LANDSCAPE, screen))
        // Device screen follows the orientation and stays inside the paint engine's limits.
        assertEquals(1080 to 2400, PaintPapers.pixels(PaintPapers.SCREEN, Orientation.PORTRAIT, screen))
        assertEquals(2400 to 1080, PaintPapers.pixels(PaintPapers.SCREEN, Orientation.LANDSCAPE, screen))
        // Custom uses millimetres at the note DPI and never exceeds MAX_SIDE.
        val custom = PaintPapers.pixels(PaintPapers.CUSTOM, Orientation.PORTRAIT, screen, 100.0, 150.0)
        assertEquals(PageSize.mmToPx(100.0, PaintPapers.DPI).roundToInt() to PageSize.mmToPx(150.0, PaintPapers.DPI).roundToInt(), custom)
        val huge = PaintPapers.pixels(PaintPapers.CUSTOM, Orientation.PORTRAIT, screen, 99999.0, 99999.0)
        assertEquals(PaintItem.MAX_SIDE, huge.first)
        assertEquals(PaintItem.MAX_SIDE, huge.second)
        assertTrue(PaintPapers.CUSTOM_MAX_MM < PageSize.CUSTOM_MAX_MM)
        assertTrue(PaintPapers.preset(PaintPapers.SQUARE)?.unit == PaintPaperUnit.PIXELS)
        assertTrue(PaintPapers.millimetres(PaintPapers.A4, Orientation.LANDSCAPE) == (297.0 to 210.0))
    }

    @Test fun customUnitsDpiAndProfilesWork() {
        // Units: cm, in and px convert through DPI; changing unit keeps the same physical size.
        assertEquals(1181 to 2362, PaintPapers.pixels(PaintPapers.CUSTOM, Orientation.PORTRAIT, screen, 10.0, 20.0, 300, PaintPaperUnit.CENTIMETRES))
        assertEquals(300 to 600, PaintPapers.pixels(PaintPapers.CUSTOM, Orientation.PORTRAIT, screen, 2.0, 4.0, 150, PaintPaperUnit.INCHES))
        assertEquals(1200 to 1800, PaintPapers.pixels(PaintPapers.CUSTOM, Orientation.PORTRAIT, screen, 1200.0, 1800.0, 72, PaintPaperUnit.PIXELS))
        assertEquals(1.0, PaintPapers.convertUnit(25.4, PaintPaperUnit.MILLIMETRES, PaintPaperUnit.INCHES, 150), 1e-6)
        assertEquals(2.54, PaintPapers.convertUnit(1.0, PaintPaperUnit.INCHES, PaintPaperUnit.CENTIMETRES, 150), 1e-6)
        assertEquals(300.0, PaintPapers.convertUnit(1.0, PaintPaperUnit.INCHES, PaintPaperUnit.PIXELS, 300), 1e-6)
        // DPI scales physical presets but not pixel presets.
        assertEquals(2480 to 3508, PaintPapers.pixels(PaintPapers.A4, Orientation.PORTRAIT, screen, dpi = 300))
        assertEquals(2048 to 2048, PaintPapers.pixels(PaintPapers.SQUARE, Orientation.PORTRAIT, screen, dpi = 600))
        assertTrue(PaintPapers.isCustomSizeValid(100.0, 150.0, PaintPaperUnit.MILLIMETRES, 150))
        assertFalse(PaintPapers.isCustomSizeValid(99999.0, 10.0, PaintPaperUnit.PIXELS, 150))
        assertFalse(PaintPapers.isCustomSizeValid(0.0, 10.0, PaintPaperUnit.PIXELS, 150))
        assertFalse(PaintPapers.isCustomSizeValid(100.0, 100.0, PaintPaperUnit.MILLIMETRES, 0))
        // RGB and CMYK profiles (ProCraft/Krita-style catalogues) are present and normalised.
        assertTrue(PaintProfiles.RGB.any { it.name == "sRGB IEC61966-2.1" })
        assertTrue(PaintProfiles.RGB.any { it.name == "Display P3" })
        assertTrue(PaintProfiles.RGB.any { it.name == "Adobe RGB (1998)" })
        assertTrue(PaintProfiles.CMYK.any { it.name == "Generic CMYK" })
        assertTrue(PaintProfiles.CMYK.size >= 4)
        assertTrue(PaintProfiles.CMYK.all { it.space == PaintProfileSpace.CMYK })
        assertEquals("generic_cmyk", PaintProfiles.normalizedId("generic_cmyk"))
        assertEquals(PaintProfiles.DEFAULT_ID, PaintProfiles.normalizedId("unknown"))
        assertTrue(PaintProfiles.isCmyk("fogra39"))
        assertFalse(PaintProfiles.isCmyk("display_p3"))
    }

    @Test fun everyDrawingReferenceProducesFiniteGeometry() {
        for (id in PaintReferences.PRESETS) {
            val g = PaintReferences.geometry(id, 1000f, 1400f)
            if (id == PaintReferences.NONE) {
                assertTrue("None should have no overlay", g.isEmpty)
                continue
            }
            assertFalse("$id should draw something", g.isEmpty)
            for (l in g.lines) {
                assertTrue("$id line x", l.x1.isFinite() && l.x2.isFinite())
                assertTrue("$id line y", l.y1.isFinite() && l.y2.isFinite())
                assertTrue("$id line weight", l.weight in RefWeight.entries)
            }
            for (c in g.circles) {
                assertTrue("$id circle", c.r > 0f && c.cx.isFinite() && c.cy.isFinite())
            }
            for (d in g.dots) {
                assertTrue("$id dot", d.r > 0f && d.cx.isFinite() && d.cy.isFinite())
            }
            for (p in g.polylines) {
                assertTrue("$id poly", p.points.size >= 4 && p.points.size % 2 == 0)
                assertTrue("$id poly finite", p.points.all { it.isFinite() })
            }
        }
        // A few distinguishing structures: hexagons/spirals are polylines, polar rings are circles,
        // dot grids are dots, and the perspective guides include an accent horizon.
        assertTrue(PaintReferences.geometry(PaintReferences.HEXAGONS, 800f, 1000f).polylines.isNotEmpty())
        assertTrue(PaintReferences.geometry(PaintReferences.GOLDEN_SPIRAL, 800f, 1000f).polylines.isNotEmpty())
        assertTrue(PaintReferences.geometry(PaintReferences.POLAR, 800f, 1000f).circles.isNotEmpty())
        assertTrue(PaintReferences.geometry(PaintReferences.ISOMETRIC_DOTS, 800f, 1000f).dots.isNotEmpty())
        for (id in listOf(PaintReferences.PERSPECTIVE_1, PaintReferences.PERSPECTIVE_2, PaintReferences.PERSPECTIVE_3)) {
            assertTrue(id, PaintReferences.geometry(id, 800f, 1000f).lines.any { it.weight == RefWeight.ACCENT })
        }
        assertTrue(PaintReferences.geometry(PaintReferences.LOGLOG, 800f, 1000f).lines.size >
            PaintReferences.geometry(PaintReferences.SEMILOG, 800f, 1000f).lines.size / 2)
        // An empty/unknown size or id draws nothing.
        assertTrue(PaintReferences.geometry(PaintReferences.GRID, 0f, 100f).isEmpty)
        assertTrue(PaintReferences.geometry("unknown", 100f, 100f).isEmpty)
    }

    @Test fun referenceIdsAreNormalisedForPersistence() {
        assertEquals(PaintReferences.GRID, PaintReferences.normalize(PaintReferences.GRID))
        assertNull(PaintReferences.normalize(PaintReferences.NONE))
        assertNull(PaintReferences.normalize(""))
        assertNull(PaintReferences.normalize("not-a-reference"))
        assertNull(PaintReferences.normalize(null))
        assertFalse(PaintReferences.hasOverlay(PaintReferences.NONE))
        assertTrue(PaintReferences.hasOverlay(PaintReferences.PERSPECTIVE_2))
    }
}
